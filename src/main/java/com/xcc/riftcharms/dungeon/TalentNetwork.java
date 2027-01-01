package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.data.EffectDescription;
import com.xcc.riftcharms.data.ThresholdEffect;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** 等级与天赋面板的数据同步与操作（独立于角色信息面板通道）。 */
public final class TalentNetwork {

    private static final String PROTOCOL_VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "talent"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private TalentNetwork() {
    }

    public record TalentLine(String id, String nameKey, int rank, int maxRank, int cost,
                             int requiredLevel, boolean unlocked, List<String> effectJson) {
    }

    public record MilestoneOptionLine(String id, String nameKey, List<String> effectJson) {
    }

    public record MilestoneLine(int level, boolean reached, String chosenId, List<MilestoneOptionLine> options) {
    }

    public record Snapshot(int level, int exp, int expToNext, int maxLevel, int talentPoints,
                           List<TalentLine> talents, List<MilestoneLine> milestones) {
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

    public record ActionMessage(String action, String id, int level) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(action);
            buffer.writeUtf(id);
            buffer.writeVarInt(level);
        }

        public static ActionMessage decode(FriendlyByteBuf buffer) {
            return new ActionMessage(buffer.readUtf(), buffer.readUtf(), buffer.readVarInt());
        }

        public static void handle(ActionMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null || player.getServer() == null) {
                    return;
                }
                MinecraftServer server = player.getServer();
                PlayerProgressData data = PlayerProgressData.get(server);
                ResourceLocation id = ResourceLocation.tryParse(message.id());
                switch (message.action()) {
                    case "allocate" -> allocate(player, data, id);
                    case "respec" -> {
                        data.resetTalents(player.getUUID());
                        ThresholdEffectManager.reconcile(player);
                    }
                    case "milestone" -> chooseMilestone(player, data, message.level(), id);
                    default -> {
                    }
                }
                sendSnapshot(player);
            });
            context.setPacketHandled(true);
        }
    }

    private static void sendSnapshot(ServerPlayer player) {
        Snapshot snapshot = buildSnapshot(player);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SnapshotMessage(
                snapshot.level(), snapshot.exp(), snapshot.expToNext(), snapshot.maxLevel(), snapshot.talentPoints(),
                snapshot.talents(), snapshot.milestones()));
    }

    private static void allocate(ServerPlayer player, PlayerProgressData data, ResourceLocation talentId) {
        if (talentId == null) {
            return;
        }
        ProgressionCatalog.TalentDef definition = ProgressionCatalog.talent(talentId);
        if (definition == null) {
            return;
        }
        int level = data.getRiftLevel(player.getUUID());
        int rank = data.getTalentRank(player.getUUID(), talentId);
        int points = data.getTalentPoints(player.getUUID());
        if (level < definition.requiredLevel() || rank >= definition.maxRank() || points < definition.costPerRank()) {
            player.displayClientMessage(Component.translatable("message.riftcharms.talent.cannot_allocate"), true);
            return;
        }
        data.setTalentRank(player.getUUID(), talentId, rank + 1);
        data.setTalentPoints(player.getUUID(), points - definition.costPerRank());
        ThresholdEffectManager.reconcile(player);
    }

    private static void chooseMilestone(ServerPlayer player, PlayerProgressData data, int milestoneLevel,
                                        ResourceLocation optionId) {
        ProgressionCatalog.MilestoneDef milestone = ProgressionCatalog.milestone(milestoneLevel);
        if (milestone == null || optionId == null) {
            return;
        }
        if (data.getRiftLevel(player.getUUID()) < milestoneLevel) {
            player.displayClientMessage(Component.translatable("message.riftcharms.talent.milestone_locked"), true);
            return;
        }
        if (data.getMilestoneChoice(player.getUUID(), milestoneLevel) != null) {
            player.displayClientMessage(Component.translatable("message.riftcharms.talent.milestone_chosen"), true);
            return;
        }
        boolean valid = milestone.options().stream().anyMatch(option -> option.id().equals(optionId));
        if (!valid) {
            return;
        }
        data.setMilestoneChoice(player.getUUID(), milestoneLevel, optionId);
        ThresholdEffectManager.reconcile(player);
    }

    private static Snapshot buildSnapshot(ServerPlayer player) {
        PlayerProgressData data = PlayerProgressData.get(player.getServer());
        ProgressionCatalog.LevelDef levels = ProgressionCatalog.levels();
        int level = data.getRiftLevel(player.getUUID());
        int exp = data.getRiftExp(player.getUUID());
        int expToNext = level >= levels.maxLevel() ? -1 : levels.expForNext(level);
        List<TalentLine> talents = new ArrayList<>();
        ProgressionCatalog.talents().values().stream()
                .sorted(Comparator.comparing(def -> def.id().toString()))
                .forEach(def -> talents.add(new TalentLine(
                        def.id().toString(), def.nameKey(),
                        data.getTalentRank(player.getUUID(), def.id()), def.maxRank(), def.costPerRank(),
                        def.requiredLevel(), level >= def.requiredLevel(), describe(def.effects()))));
        List<MilestoneLine> milestones = new ArrayList<>();
        ProgressionCatalog.milestones().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    ProgressionCatalog.MilestoneDef milestone = entry.getValue();
                    ResourceLocation chosen = data.getMilestoneChoice(player.getUUID(), entry.getKey());
                    List<MilestoneOptionLine> options = new ArrayList<>();
                    for (ProgressionCatalog.MilestoneOption option : milestone.options()) {
                        options.add(new MilestoneOptionLine(option.id().toString(), option.nameKey(),
                                describe(option.effects())));
                    }
                    milestones.add(new MilestoneLine(entry.getKey(), level >= entry.getKey(),
                            chosen == null ? "" : chosen.toString(), List.copyOf(options)));
                });
        return new Snapshot(level, exp, expToNext, levels.maxLevel(), data.getTalentPoints(player.getUUID()),
                List.copyOf(talents), List.copyOf(milestones));
    }

    private static List<String> describe(List<ThresholdEffect> effects) {
        List<String> result = new ArrayList<>();
        for (ThresholdEffect effect : effects) {
            result.add(Component.Serializer.toJson(EffectDescription.describe(effect)));
        }
        return List.copyOf(result);
    }

    @SuppressWarnings("unchecked")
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
                                  List<TalentLine> talents, List<MilestoneLine> milestones) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(level);
            buffer.writeVarInt(exp);
            buffer.writeInt(expToNext);
            buffer.writeVarInt(maxLevel);
            buffer.writeVarInt(talentPoints);
            buffer.writeVarInt(talents.size());
            for (TalentLine talent : talents) {
                buffer.writeUtf(talent.id());
                buffer.writeUtf(talent.nameKey());
                buffer.writeVarInt(talent.rank());
                buffer.writeVarInt(talent.maxRank());
                buffer.writeVarInt(talent.cost());
                buffer.writeVarInt(talent.requiredLevel());
                buffer.writeBoolean(talent.unlocked());
                writeStrings(buffer, talent.effectJson());
            }
            buffer.writeVarInt(milestones.size());
            for (MilestoneLine milestone : milestones) {
                buffer.writeVarInt(milestone.level());
                buffer.writeBoolean(milestone.reached());
                buffer.writeUtf(milestone.chosenId());
                buffer.writeVarInt(milestone.options().size());
                for (MilestoneOptionLine option : milestone.options()) {
                    buffer.writeUtf(option.id());
                    buffer.writeUtf(option.nameKey());
                    writeStrings(buffer, option.effectJson());
                }
            }
        }

        public static SnapshotMessage decode(FriendlyByteBuf buffer) {
            int level = buffer.readVarInt();
            int exp = buffer.readVarInt();
            int expToNext = buffer.readInt();
            int maxLevel = buffer.readVarInt();
            int points = buffer.readVarInt();
            int talentCount = buffer.readVarInt();
            List<TalentLine> talents = new ArrayList<>(talentCount);
            for (int i = 0; i < talentCount; i++) {
                String id = buffer.readUtf();
                String nameKey = buffer.readUtf();
                int rank = buffer.readVarInt();
                int maxRank = buffer.readVarInt();
                int cost = buffer.readVarInt();
                int requiredLevel = buffer.readVarInt();
                boolean unlocked = buffer.readBoolean();
                List<String> effects = readStrings(buffer);
                talents.add(new TalentLine(id, nameKey, rank, maxRank, cost, requiredLevel, unlocked, effects));
            }
            int milestoneCount = buffer.readVarInt();
            List<MilestoneLine> milestones = new ArrayList<>(milestoneCount);
            for (int i = 0; i < milestoneCount; i++) {
                int milestoneLevel = buffer.readVarInt();
                boolean reached = buffer.readBoolean();
                String chosen = buffer.readUtf();
                int optionCount = buffer.readVarInt();
                List<MilestoneOptionLine> options = new ArrayList<>(optionCount);
                for (int j = 0; j < optionCount; j++) {
                    String optionId = buffer.readUtf();
                    String nameKey = buffer.readUtf();
                    options.add(new MilestoneOptionLine(optionId, nameKey, readStrings(buffer)));
                }
                milestones.add(new MilestoneLine(milestoneLevel, reached, chosen, List.copyOf(options)));
            }
            return new SnapshotMessage(level, exp, expToNext, maxLevel, points,
                    List.copyOf(talents), List.copyOf(milestones));
        }

        public static void handle(SnapshotMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.TalentClientState.accept(new Snapshot(
                            message.level(), message.exp(), message.expToNext(), message.maxLevel(),
                            message.talentPoints(), message.talents(), message.milestones()))));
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

    public static void allocate(String talentId) {
        CHANNEL.sendToServer(new ActionMessage("allocate", talentId, 0));
    }

    public static void respec() {
        CHANNEL.sendToServer(new ActionMessage("respec", "", 0));
    }

    public static void chooseMilestone(int level, String optionId) {
        CHANNEL.sendToServer(new ActionMessage("milestone", optionId, level));
    }
}
