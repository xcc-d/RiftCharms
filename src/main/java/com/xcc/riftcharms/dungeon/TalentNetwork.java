package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.ProficiencyManager;
import com.xcc.riftcharms.data.EffectDescription;
import com.xcc.riftcharms.data.ThresholdEffect;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** 天赋树面板的数据同步与加点/洗点操作（独立于角色信息面板通道）。 */
public final class TalentNetwork {

    private static final String PROTOCOL_VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "talent"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private TalentNetwork() {
    }

    public record TalentNodeLine(String id, String nameKey, String descriptionKey,
                                 double x, double y, String kind, int cost,
                                 int requiredLevel, int requiredMastery, String exclusiveGroup,
                                 boolean allocated, boolean available,
                                 List<String> connections, List<String> effectJson) {
    }

    public record Snapshot(int level, int exp, int expToNext, int maxLevel, int talentPoints,
                           int masteryTotal, int masteryMax, List<TalentNodeLine> nodes) {
    }

    public record RequestMessage() {
        public void encode(FriendlyByteBuf buffer) {
        }

        public static RequestMessage decode(FriendlyByteBuf buffer) {
            return new RequestMessage();
        }

        public static void handle(RequestMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.getServer() != null) {
                    sendSnapshot(player);
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record ActionMessage(String action, String id) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(action);
            buffer.writeUtf(id);
        }

        public static ActionMessage decode(FriendlyByteBuf buffer) {
            return new ActionMessage(buffer.readUtf(), buffer.readUtf());
        }

        public static void handle(ActionMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null || player.getServer() == null) {
                    return;
                }
                PlayerProgressData data = PlayerProgressData.get(player.getServer());
                announceMigration(player, data);
                ResourceLocation id = ResourceLocation.tryParse(message.id());
                switch (message.action()) {
                    case "allocate" -> allocate(player, data, id);
                    case "respec" -> {
                        int refunded = data.resetTalents(player.getUUID());
                        ThresholdEffectManager.reconcile(player);
                        player.displayClientMessage(
                                Component.translatable("message.riftcharms.talent.respec_done", refunded), true);
                    }
                    default -> {
                    }
                }
                sendSnapshot(player);
            });
            context.setPacketHandled(true);
        }
    }

    private static void announceMigration(ServerPlayer player, PlayerProgressData data) {
        int migrated = data.migrateLegacyTalents(player.getUUID());
        if (migrated > 0) {
            ThresholdEffectManager.reconcile(player);
            player.displayClientMessage(
                    Component.translatable("message.riftcharms.talent.legacy_refunded", migrated), false);
        }
    }

    private static void sendSnapshot(ServerPlayer player) {
        Snapshot snapshot = buildSnapshot(player);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SnapshotMessage(
                snapshot.level(), snapshot.exp(), snapshot.expToNext(), snapshot.maxLevel(), snapshot.talentPoints(),
                snapshot.masteryTotal(), snapshot.masteryMax(), snapshot.nodes()));
    }

    private static void allocate(ServerPlayer player, PlayerProgressData data, ResourceLocation nodeId) {
        if (nodeId == null) {
            return;
        }
        ProgressionCatalog.TalentNodeDef definition = ProgressionCatalog.treeNode(nodeId);
        if (definition == null || definition.isStart()) {
            return;
        }
        if (data.getTalentRank(player.getUUID(), nodeId) > 0) {
            return;
        }
        int level = data.getRiftLevel(player.getUUID());
        int mastery = ProficiencyManager.totalLevel(player);
        int points = data.getTalentPoints(player.getUUID());
        if (level < definition.requiredLevel()) {
            player.displayClientMessage(
                    Component.translatable("message.riftcharms.talent.locked_level"), true);
            return;
        }
        if (mastery < definition.requiredMastery()) {
            player.displayClientMessage(
                    Component.translatable("message.riftcharms.talent.locked_mastery"), true);
            return;
        }
        if (!hasAllocatedConnection(player, data, definition)) {
            player.displayClientMessage(
                    Component.translatable("message.riftcharms.talent.no_connection"), true);
            return;
        }
        if (hasExclusiveConflict(player, data, definition)) {
            player.displayClientMessage(
                    Component.translatable("message.riftcharms.talent.exclusive_conflict"), true);
            return;
        }
        if (points < definition.cost()) {
            player.displayClientMessage(
                    Component.translatable("message.riftcharms.talent.not_enough_points"), true);
            return;
        }
        data.setTalentRank(player.getUUID(), nodeId, 1);
        data.setTalentPoints(player.getUUID(), points - definition.cost());
        ThresholdEffectManager.reconcile(player);
    }

    private static boolean hasAllocatedConnection(ServerPlayer player, PlayerProgressData data,
                                                  ProgressionCatalog.TalentNodeDef definition) {
        for (ResourceLocation connection : definition.connections()) {
            if (isAllocated(data, player, connection)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAllocated(PlayerProgressData data, ServerPlayer player, ResourceLocation nodeId) {
        ProgressionCatalog.TalentNodeDef definition = ProgressionCatalog.treeNode(nodeId);
        return definition != null && (definition.isStart()
                || data.getTalentRank(player.getUUID(), nodeId) > 0);
    }

    private static boolean hasExclusiveConflict(ServerPlayer player, PlayerProgressData data,
                                                ProgressionCatalog.TalentNodeDef definition) {
        String group = definition.exclusiveGroup();
        if (group == null || group.isBlank()) {
            return false;
        }
        for (ProgressionCatalog.TalentNodeDef other : ProgressionCatalog.treeNodes().values()) {
            if (!other.id().equals(definition.id()) && group.equals(other.exclusiveGroup())
                    && data.getTalentRank(player.getUUID(), other.id()) > 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean canAllocate(ServerPlayer player, PlayerProgressData data,
                                       ProgressionCatalog.TalentNodeDef definition) {
        if (definition.isStart() || data.getTalentRank(player.getUUID(), definition.id()) > 0) {
            return false;
        }
        return data.getRiftLevel(player.getUUID()) >= definition.requiredLevel()
                && ProficiencyManager.totalLevel(player) >= definition.requiredMastery()
                && data.getTalentPoints(player.getUUID()) >= definition.cost()
                && hasAllocatedConnection(player, data, definition)
                && !hasExclusiveConflict(player, data, definition);
    }

    private static Snapshot buildSnapshot(ServerPlayer player) {
        PlayerProgressData data = PlayerProgressData.get(player.getServer());
        announceMigration(player, data);
        ProgressionCatalog.LevelDef levels = ProgressionCatalog.levels();
        int level = data.getRiftLevel(player.getUUID());
        int exp = data.getRiftExp(player.getUUID());
        int expToNext = level >= levels.maxLevel() ? -1 : levels.expForNext(level);
        int masteryTotal = ProficiencyManager.totalLevel(player);
        int masteryMax = ProficiencyManager.maxTotalLevel();
        List<TalentNodeLine> nodes = new ArrayList<>();
        ProgressionCatalog.treeNodes().values().stream()
                .sorted(Comparator.comparing(def -> def.id().toString()))
                .forEach(def -> {
                    boolean allocated = def.isStart() || data.getTalentRank(player.getUUID(), def.id()) > 0;
                    List<String> connections = new ArrayList<>(def.connections().size());
                    for (ResourceLocation connection : def.connections()) {
                        connections.add(connection.toString());
                    }
                    nodes.add(new TalentNodeLine(
                            def.id().toString(), def.nameKey(), def.descriptionKey(),
                            def.x(), def.y(), def.kind(), def.cost(),
                            def.requiredLevel(), def.requiredMastery(), def.exclusiveGroup(),
                            allocated, canAllocate(player, data, def),
                            List.copyOf(connections), describe(def.effects())));
                });
        return new Snapshot(level, exp, expToNext, levels.maxLevel(), data.getTalentPoints(player.getUUID()),
                masteryTotal, masteryMax, List.copyOf(nodes));
    }

    private static List<String> describe(List<ThresholdEffect> effects) {
        List<String> result = new ArrayList<>();
        for (ThresholdEffect effect : effects) {
            result.add(Component.Serializer.toJson(EffectDescription.describe(effect)));
        }
        return List.copyOf(result);
    }

    private static List<String> readStrings(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<String> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(buffer.readUtf(32767));
        }
        return List.copyOf(list);
    }

    private static void writeStrings(FriendlyByteBuf buffer, List<String> list) {
        buffer.writeVarInt(list.size());
        for (String value : list) {
            buffer.writeUtf(value, 32767);
        }
    }

    public record SnapshotMessage(int level, int exp, int expToNext, int maxLevel, int talentPoints,
                                  int masteryTotal, int masteryMax, List<TalentNodeLine> nodes) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(level);
            buffer.writeVarInt(exp);
            buffer.writeInt(expToNext);
            buffer.writeVarInt(maxLevel);
            buffer.writeVarInt(talentPoints);
            buffer.writeVarInt(masteryTotal);
            buffer.writeVarInt(masteryMax);
            buffer.writeVarInt(nodes.size());
            for (TalentNodeLine node : nodes) {
                buffer.writeUtf(node.id());
                buffer.writeUtf(node.nameKey());
                buffer.writeUtf(node.descriptionKey());
                buffer.writeDouble(node.x());
                buffer.writeDouble(node.y());
                buffer.writeUtf(node.kind());
                buffer.writeVarInt(node.cost());
                buffer.writeVarInt(node.requiredLevel());
                buffer.writeVarInt(node.requiredMastery());
                buffer.writeUtf(node.exclusiveGroup());
                buffer.writeBoolean(node.allocated());
                buffer.writeBoolean(node.available());
                writeStrings(buffer, node.connections());
                writeStrings(buffer, node.effectJson());
            }
        }

        public static SnapshotMessage decode(FriendlyByteBuf buffer) {
            int level = buffer.readVarInt();
            int exp = buffer.readVarInt();
            int expToNext = buffer.readInt();
            int maxLevel = buffer.readVarInt();
            int points = buffer.readVarInt();
            int masteryTotal = buffer.readVarInt();
            int masteryMax = buffer.readVarInt();
            int nodeCount = buffer.readVarInt();
            List<TalentNodeLine> nodes = new ArrayList<>(nodeCount);
            for (int i = 0; i < nodeCount; i++) {
                String id = buffer.readUtf();
                String nameKey = buffer.readUtf();
                String descriptionKey = buffer.readUtf();
                double x = buffer.readDouble();
                double y = buffer.readDouble();
                String kind = buffer.readUtf();
                int cost = buffer.readVarInt();
                int requiredLevel = buffer.readVarInt();
                int requiredMastery = buffer.readVarInt();
                String exclusiveGroup = buffer.readUtf();
                boolean allocated = buffer.readBoolean();
                boolean available = buffer.readBoolean();
                List<String> connections = readStrings(buffer);
                List<String> effects = readStrings(buffer);
                nodes.add(new TalentNodeLine(id, nameKey, descriptionKey, x, y, kind, cost,
                        requiredLevel, requiredMastery, exclusiveGroup, allocated, available,
                        connections, effects));
            }
            return new SnapshotMessage(level, exp, expToNext, maxLevel, points,
                    masteryTotal, masteryMax, List.copyOf(nodes));
        }

        public static void handle(SnapshotMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.TalentClientState.accept(new Snapshot(
                            message.level(), message.exp(), message.expToNext(), message.maxLevel(),
                            message.talentPoints(), message.masteryTotal(), message.masteryMax(),
                            message.nodes()))));
            context.setPacketHandled(true);
        }
    }

    public static void register() {
        CHANNEL.registerMessage(0, RequestMessage.class, RequestMessage::encode, RequestMessage::decode,
                RequestMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, ActionMessage.class, ActionMessage::encode, ActionMessage::decode,
                ActionMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, SnapshotMessage.class, SnapshotMessage::encode, SnapshotMessage::decode,
                SnapshotMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void requestSnapshot() {
        CHANNEL.sendToServer(new RequestMessage());
    }

    public static void allocate(String nodeId) {
        CHANNEL.sendToServer(new ActionMessage("allocate", nodeId));
    }

    public static void respec() {
        CHANNEL.sendToServer(new ActionMessage("respec", ""));
    }
}
