package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 副本会话管理：入场校验、会话生命周期、每 tick 驱动与事件转发。
 */
public final class DungeonManager {

    public static final ResourceKey<Level> RIFT_DIMENSION = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(RiftCharms.MODID, "rift_dungeon"));
    public static final ResourceLocation DEFAULT_DUNGEON = new ResourceLocation(RiftCharms.MODID, "rift_spire");
    public static final int MAX_PARTY_SIZE = 4;
    public static final double PARTY_RADIUS = 16.0;

    private static final Map<UUID, DungeonSession> BY_PLAYER = new LinkedHashMap<>();
    private static final Map<UUID, PendingLootPopup> PENDING_LOOT_POPUPS = new LinkedHashMap<>();
    private static final Map<UUID, InviteSession> INVITES_BY_LEADER = new LinkedHashMap<>();
    private static final java.util.Random RANDOM = new java.util.Random();
    private static final long INVITE_TIMEOUT_MS = 15_000L;
    private static int nextArena = 0;
    private static MinecraftServer lastServer;

    private enum InviteStatus {
        PENDING, READY, DECLINED, EXPIRED
    }

    private static final class InviteSession {
        final UUID leaderId;
        final String leaderName;
        final String dungeonId;
        final Map<UUID, InviteStatus> statuses = new LinkedHashMap<>();
        final long expireAtMs;
        int lastSecondsLeft = -1;
        boolean dirty = true;

        InviteSession(UUID leaderId, String leaderName, String dungeonId, long expireAtMs) {
            this.leaderId = leaderId;
            this.leaderName = leaderName;
            this.dungeonId = dungeonId;
            this.expireAtMs = expireAtMs;
        }
    }

    private static final class PendingLootPopup {
        final List<ItemStack> stacks;
        int delayTicks;

        PendingLootPopup(List<ItemStack> stacks, int delayTicks) {
            this.stacks = stacks;
            this.delayTicks = delayTicks;
        }
    }

    private DungeonManager() {
    }

    /** 传送回主世界后延迟弹出战利品结算界面，避免维度切换把界面关闭。 */
    public static void queueLootPopup(ServerPlayer player, List<ItemStack> stacks) {
        if (player == null || stacks == null || stacks.isEmpty()) {
            return;
        }
        PENDING_LOOT_POPUPS.put(player.getUUID(), new PendingLootPopup(List.copyOf(stacks), 10));
    }

    private static void tickLootPopups(MinecraftServer server) {
        if (PENDING_LOOT_POPUPS.isEmpty()) {
            return;
        }
        java.util.Iterator<Map.Entry<UUID, PendingLootPopup>> iterator = PENDING_LOOT_POPUPS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, PendingLootPopup> entry = iterator.next();
            PendingLootPopup popup = entry.getValue();
            if (popup.delayTicks > 0) {
                popup.delayTicks--;
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                DungeonNetwork.sendLootResult(player, popup.stacks);
            }
            iterator.remove();
        }
    }

    public static MinecraftServer server() {
        return lastServer;
    }

    static void register(DungeonSession session) {
        for (UUID id : session.members()) {
            BY_PLAYER.put(id, session);
        }
    }

    static void unregister(DungeonSession session) {
        for (UUID id : session.members()) {
            BY_PLAYER.remove(id, session);
        }
    }

    public static boolean isInDungeon(ServerPlayer player) {
        return player != null && isInDungeon(player.getUUID());
    }

    public static boolean isInDungeon(UUID playerId) {
        DungeonSession session = BY_PLAYER.get(playerId);
        return session != null && !session.isFinished();
    }

    public static DungeonSession sessionOf(UUID playerId) {
        DungeonSession session = BY_PLAYER.get(playerId);
        return session == null || session.isFinished() ? null : session;
    }

    public static int partySizeOf(ServerPlayer player) {
        DungeonSession session = sessionOf(player.getUUID());
        return session == null ? 1 : session.partySize();
    }

    public static boolean startDungeon(MinecraftServer server, ServerPlayer leader, String difficultyName,
                                       List<UUID> requestedMembers) {
        return startDungeon(server, leader, difficultyName, requestedMembers, true);
    }

    public static boolean startDungeonDebug(MinecraftServer server, ServerPlayer leader, String difficultyName) {
        return startDungeon(server, leader, difficultyName, List.of(), false);
    }

    /** 右键裂隙钥匙：附近没人直接开始；附近有人则发起邀请，由发起者确认后开始。 */
    public static void beginKeyUse(MinecraftServer server, ServerPlayer leader) {
        lastServer = server;
        if (isInDungeon(leader)) {
            leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.already_in"), true);
            return;
        }
        DungeonCatalog.DungeonDef definition = DungeonCatalog.dungeon(DEFAULT_DUNGEON);
        if (definition == null) {
            leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.data_missing"), false);
            return;
        }
        if (!hasKey(leader)) {
            leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.key_missing"), true);
            return;
        }
        InviteSession existing = INVITES_BY_LEADER.get(leader.getUUID());
        if (existing != null) {
            sendLobby(server, existing);
            return;
        }
        detachFromInvite(server, leader.getUUID());
        List<ServerPlayer> nearby = new ArrayList<>();
        for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
            if (candidate.getUUID().equals(leader.getUUID()) || candidate.level() != leader.level()) {
                continue;
            }
            if (isInDungeon(candidate) || isInAnyInvite(candidate.getUUID())) {
                continue;
            }
            if (candidate.distanceToSqr(leader) <= PARTY_RADIUS * PARTY_RADIUS) {
                nearby.add(candidate);
            }
        }
        nearby.sort(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(leader)));
        if (nearby.isEmpty()) {
            // 附近无人：不邀请，直接打开难度选择界面，仍由玩家确认开始
            List<String> difficulties = new ArrayList<>(definition.difficulties().keySet());
            difficulties.sort(String::compareTo);
            List<DungeonNetwork.MemberLine> lines = List.of(
                    new DungeonNetwork.MemberLine(leader.getDisplayName().getString(), "leader"));
            DungeonNetwork.sendPartyLobby(leader, definition.id().toString(), definition.recommendedLevel(),
                    difficulties, 0, lines);
            return;
        }
        InviteSession invite = new InviteSession(leader.getUUID(), leader.getDisplayName().getString(),
                definition.id().toString(), System.currentTimeMillis() + INVITE_TIMEOUT_MS);
        int maxInvites = MAX_PARTY_SIZE - 1;
        for (int i = 0; i < nearby.size() && i < maxInvites; i++) {
            invite.statuses.put(nearby.get(i).getUUID(), InviteStatus.PENDING);
        }
        INVITES_BY_LEADER.put(leader.getUUID(), invite);
        sendLobby(server, invite);
        int seconds = secondsLeft(invite);
        for (UUID inviteeId : invite.statuses.keySet()) {
            ServerPlayer invitee = server.getPlayerList().getPlayer(inviteeId);
            if (invitee != null) {
                DungeonNetwork.sendInvitePrompt(invitee, leader.getDisplayName().getString(),
                        invite.dungeonId, seconds, "pending");
            }
        }
        leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.invite_sent",
                invite.statuses.size()), false);
    }

    /** 发起者在队伍界面点击开始：只带已准备的玩家（没有也已可单人开始），此时才消耗钥匙。 */
    public static boolean startParty(MinecraftServer server, ServerPlayer leader, String difficultyName) {
        lastServer = server;
        InviteSession invite = INVITES_BY_LEADER.get(leader.getUUID());
        if (invite == null) {
            return startDungeon(server, leader, difficultyName, List.of(), true);
        }
        List<UUID> ready = new ArrayList<>();
        for (Map.Entry<UUID, InviteStatus> entry : invite.statuses.entrySet()) {
            if (entry.getValue() == InviteStatus.READY) {
                ServerPlayer candidate = server.getPlayerList().getPlayer(entry.getKey());
                if (candidate != null && !isInDungeon(candidate) && candidate.level() == leader.level()
                        && candidate.distanceToSqr(leader) <= PARTY_RADIUS * PARTY_RADIUS) {
                    ready.add(entry.getKey());
                }
            }
        }
        if (!startDungeon(server, leader, difficultyName, ready, true)) {
            return false;
        }
        INVITES_BY_LEADER.remove(leader.getUUID());
        int seconds = secondsLeft(invite);
        for (UUID inviteeId : invite.statuses.keySet()) {
            ServerPlayer invitee = server.getPlayerList().getPlayer(inviteeId);
            if (invitee != null) {
                String status = ready.contains(inviteeId) ? "started" : "cancelled";
                DungeonNetwork.sendInvitePrompt(invitee, invite.leaderName, invite.dungeonId, seconds, status);
            }
        }
        return true;
    }

    public static void handleInviteResponse(MinecraftServer server, ServerPlayer invitee, boolean ready) {
        lastServer = server;
        for (InviteSession invite : INVITES_BY_LEADER.values()) {
            InviteStatus current = invite.statuses.get(invitee.getUUID());
            if (current == null || current == InviteStatus.EXPIRED) {
                continue;
            }
            invite.statuses.put(invitee.getUUID(), ready ? InviteStatus.READY : InviteStatus.DECLINED);
            invite.dirty = true;
            DungeonNetwork.sendInvitePrompt(invitee, invite.leaderName, invite.dungeonId,
                    secondsLeft(invite), ready ? "ready" : "declined");
            sendLobby(server, invite);
            return;
        }
    }

    public static void cancelParty(MinecraftServer server, ServerPlayer leader) {
        lastServer = server;
        if (leader == null) {
            return;
        }
        InviteSession invite = INVITES_BY_LEADER.remove(leader.getUUID());
        if (invite == null) {
            return;
        }
        int seconds = secondsLeft(invite);
        for (UUID inviteeId : invite.statuses.keySet()) {
            ServerPlayer invitee = server.getPlayerList().getPlayer(inviteeId);
            if (invitee != null) {
                DungeonNetwork.sendInvitePrompt(invitee, invite.leaderName, invite.dungeonId, seconds, "cancelled");
            }
        }
    }

    private static void detachFromInvite(MinecraftServer server, UUID playerId) {
        for (InviteSession invite : new ArrayList<>(INVITES_BY_LEADER.values())) {
            if (invite.statuses.remove(playerId) != null) {
                invite.dirty = true;
                sendLobby(server, invite);
            }
        }
    }

    private static boolean isInAnyInvite(UUID playerId) {
        if (INVITES_BY_LEADER.containsKey(playerId)) {
            return true;
        }
        for (InviteSession invite : INVITES_BY_LEADER.values()) {
            if (invite.statuses.containsKey(playerId)) {
                return true;
            }
        }
        return false;
    }

    private static int secondsLeft(InviteSession invite) {
        long remain = invite.expireAtMs - System.currentTimeMillis();
        return (int) Math.max(0L, (remain + 999L) / 1000L);
    }

    private static void sendLobby(MinecraftServer server, InviteSession invite) {
        ServerPlayer leader = server.getPlayerList().getPlayer(invite.leaderId);
        if (leader == null) {
            return;
        }
        DungeonCatalog.DungeonDef definition = DungeonCatalog.dungeon(DEFAULT_DUNGEON);
        if (definition == null) {
            return;
        }
        List<String> difficulties = new ArrayList<>(definition.difficulties().keySet());
        difficulties.sort(String::compareTo);
        List<DungeonNetwork.MemberLine> lines = new ArrayList<>();
        lines.add(new DungeonNetwork.MemberLine(leader.getDisplayName().getString(), "leader"));
        for (Map.Entry<UUID, InviteStatus> entry : invite.statuses.entrySet()) {
            ServerPlayer member = server.getPlayerList().getPlayer(entry.getKey());
            if (member == null) {
                continue;
            }
            lines.add(new DungeonNetwork.MemberLine(member.getDisplayName().getString(),
                    entry.getValue().name().toLowerCase()));
        }
        DungeonNetwork.sendPartyLobby(leader, invite.dungeonId, definition.recommendedLevel(), difficulties,
                secondsLeft(invite), lines);
        invite.dirty = false;
        invite.lastSecondsLeft = secondsLeft(invite);
    }

    private static void tickInvites(MinecraftServer server) {
        if (INVITES_BY_LEADER.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (InviteSession invite : new ArrayList<>(INVITES_BY_LEADER.values())) {
            ServerPlayer leader = server.getPlayerList().getPlayer(invite.leaderId);
            if (leader == null) {
                INVITES_BY_LEADER.remove(invite.leaderId);
                int seconds = secondsLeft(invite);
                for (UUID inviteeId : invite.statuses.keySet()) {
                    ServerPlayer invitee = server.getPlayerList().getPlayer(inviteeId);
                    if (invitee != null) {
                        DungeonNetwork.sendInvitePrompt(invitee, invite.leaderName, invite.dungeonId, seconds,
                                "cancelled");
                    }
                }
                continue;
            }
            boolean changed = false;
            for (Map.Entry<UUID, InviteStatus> entry : new ArrayList<>(invite.statuses.entrySet())) {
                ServerPlayer invitee = server.getPlayerList().getPlayer(entry.getKey());
                if (invitee == null) {
                    invite.statuses.remove(entry.getKey());
                    changed = true;
                    continue;
                }
                if (entry.getValue() == InviteStatus.PENDING && now >= invite.expireAtMs) {
                    entry.setValue(InviteStatus.EXPIRED);
                    changed = true;
                    DungeonNetwork.sendInvitePrompt(invitee, leader.getDisplayName().getString(),
                            invite.dungeonId, 0, "expired");
                }
            }
            int seconds = secondsLeft(invite);
            if (changed) {
                invite.dirty = true;
            }
            if (invite.dirty || seconds != invite.lastSecondsLeft) {
                sendLobby(server, invite);
            }
        }
    }

    private static boolean hasKey(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(ModDungeonItems.RIFT_KEY.get())) {
                return true;
            }
        }
        return false;
    }

    private static boolean startDungeon(MinecraftServer server, ServerPlayer leader, String difficultyName,
                                        List<UUID> requestedMembers, boolean requireKey) {
        lastServer = server;
        if (isInDungeon(leader)) {
            leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.already_in"), true);
            return false;
        }
        DungeonCatalog.DungeonDef definition = DungeonCatalog.dungeon(DEFAULT_DUNGEON);
        if (definition == null) {
            leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.data_missing"), false);
            return false;
        }
        DungeonCatalog.DifficultyDef difficulty = definition.difficulties().get(difficultyName);
        if (difficulty == null) {
            difficultyName = "normal";
            difficulty = definition.difficulties().get("normal");
        }
        if (server.getLevel(RIFT_DIMENSION) == null) {
            leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.dimension_missing"), false);
            return false;
        }
        List<ServerPlayer> members = new ArrayList<>();
        members.add(leader);
        if (requestedMembers != null) {
            for (UUID id : requestedMembers) {
                if (members.size() >= MAX_PARTY_SIZE) {
                    break;
                }
                if (id.equals(leader.getUUID())) {
                    continue;
                }
                ServerPlayer candidate = server.getPlayerList().getPlayer(id);
                if (candidate == null || isInDungeon(candidate)) {
                    continue;
                }
                if (candidate.level() != leader.level()
                        || candidate.distanceToSqr(leader) > PARTY_RADIUS * PARTY_RADIUS) {
                    continue;
                }
                members.add(candidate);
            }
        }
        for (ServerPlayer member : members) {
            if (isInDungeon(member)) {
                leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.member_busy",
                        member.getDisplayName()), true);
                return false;
            }
        }
        if (requireKey && !consumeKey(leader)) {
            leader.displayClientMessage(Component.translatable("message.riftcharms.dungeon.key_missing"), true);
            return false;
        }
        DungeonSession session = new DungeonSession(definition, difficultyName, difficulty, members, nextArena++);
        register(session);
        for (ServerPlayer member : members) {
            member.displayClientMessage(Component.translatable("message.riftcharms.dungeon.enter",
                    definition.recommendedLevel(), difficultyName, members.size()), false);
        }
        session.start(server);
        return true;
    }

    private static boolean consumeKey(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(ModDungeonItems.RIFT_KEY.get())) {
                stack.shrink(1);
                player.inventoryMenu.broadcastChanges();
                return true;
            }
        }
        return false;
    }

    public static void tick(MinecraftServer server) {
        lastServer = server;
        tickInvites(server);
        tickLootPopups(server);
        if (BY_PLAYER.isEmpty()) {
            return;
        }
        for (DungeonSession session : new ArrayList<>(Set.copyOf(BY_PLAYER.values()))) {
            if (!session.isFinished()) {
                session.tick(server);
            }
        }
    }

    public static void onMobDeath(MinecraftServer server, ServerPlayer killer, UUID entityId, boolean boss) {
        lastServer = server;
        // 从怪物持久化数据中已确认所属会话，由事件层传入 killer 所在会话兜底
        DungeonSession session = null;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            DungeonSession candidate = sessionOf(player.getUUID());
            if (candidate != null) {
                session = candidate;
                break;
            }
        }
        if (session != null) {
            session.onMobDeath(server, entityId, boss);
        }
    }

    public static void onMobDeathForSession(MinecraftServer server, UUID sessionId, UUID entityId, boolean boss) {
        lastServer = server;
        for (DungeonSession session : new ArrayList<>(Set.copyOf(BY_PLAYER.values()))) {
            if (session.sessionId.equals(sessionId)) {
                session.onMobDeath(server, entityId, boss);
                return;
            }
        }
    }

    public static void onPlayerDeath(MinecraftServer server, ServerPlayer player) {
        lastServer = server;
        DungeonSession session = sessionOf(player.getUUID());
        if (session != null) {
            session.onPlayerDeath(server, player);
        }
    }

    public static void handleBranchTrialResponse(MinecraftServer server, ServerPlayer player, boolean accept) {
        lastServer = server;
        DungeonSession session = sessionOf(player.getUUID());
        if (session != null) {
            session.handleBranchTrialResponse(server, player, accept);
        }
    }

    public static void onPortalBlock(MinecraftServer server, ServerPlayer player, BlockPos pos) {
        lastServer = server;
        DungeonSession session = sessionOf(player.getUUID());
        if (session != null) {
            session.onPortalBlockUse(server, player, pos);
        }
    }

    public static void onLogout(MinecraftServer server, ServerPlayer player) {
        lastServer = server;
        InviteSession invite = INVITES_BY_LEADER.get(player.getUUID());
        if (invite != null) {
            cancelParty(server, player);
        }
        detachFromInvite(server, player.getUUID());
        DungeonSession session = sessionOf(player.getUUID());
        if (session != null) {
            session.onLogout(server, player);
        }
        BY_PLAYER.remove(player.getUUID());
    }

    public static void abandon(MinecraftServer server, ServerPlayer player) {
        lastServer = server;
        DungeonSession session = sessionOf(player.getUUID());
        if (session != null) {
            session.abandon(server);
        }
    }

    public static void onDimensionChanged(MinecraftServer server, ServerPlayer player) {
        lastServer = server;
        DungeonSession session = sessionOf(player.getUUID());
        if (session != null && !player.level().dimension().equals(RIFT_DIMENSION)) {
            session.removeMember(server, player.getUUID());
        }
    }

    public static Map<UUID, DungeonSession> activeSessions() {
        return java.util.Collections.unmodifiableMap(BY_PLAYER);
    }
}
