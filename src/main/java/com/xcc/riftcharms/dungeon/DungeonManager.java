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
    private static final java.util.Random RANDOM = new java.util.Random();
    private static int nextArena = 0;
    private static MinecraftServer lastServer;

    private DungeonManager() {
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

    public static void onPortalBlock(MinecraftServer server, ServerPlayer player, BlockPos pos) {
        lastServer = server;
        DungeonSession session = sessionOf(player.getUUID());
        if (session != null) {
            session.onPortalBlockUse(server, player, pos);
        }
    }

    public static void onLogout(MinecraftServer server, ServerPlayer player) {
        lastServer = server;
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
