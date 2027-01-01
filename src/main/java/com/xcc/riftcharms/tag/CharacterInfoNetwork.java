package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.affix.PassiveCatalog;
import com.xcc.riftcharms.affix.PassiveEffects;
import com.xcc.riftcharms.affix.PassiveSelection;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.ProficiencyManager;
import com.xcc.riftcharms.affix.ProficiencyTables;
import com.xcc.riftcharms.data.EffectDescription;
import com.xcc.riftcharms.data.PassiveDefinition;
import com.xcc.riftcharms.data.ProficiencyTable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 角色信息面板的数据同步（roadmap P0-T12 / P0-T06 / P0-T07）：
 * 客户端打开面板时请求，服务端根据 TagTracker / TagThresholds / 熟练度 / 被动生成快照并回发；
 * 客户端点击被动行时通过独立消息请求切换装配。
 */
public final class CharacterInfoNetwork {

    private static final String PROTOCOL_VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "character_info"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private CharacterInfoNetwork() {
    }

    public record TierLine(int threshold, boolean reached, List<String> effectJson) {
    }

    public record TagLine(String tagId, int count, List<TierLine> tiers) {
    }

    public record MasteryLine(String tagId, double points, int level, int maxLevel, double nextThreshold) {
    }

    public record PassiveLine(String id, String tagId, int level, boolean unlocked, boolean equipped,
                              boolean active, List<String> effectJson) {
    }

    public record Snapshot(List<TagLine> tags, List<MasteryLine> masteries, List<PassiveLine> passives,
                           int passiveSlotsUsed, int passiveSlotsLimit) {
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
                if (player != null) {
                    CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildSnapshot(player));
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record TogglePassiveMessage(String passiveId) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(passiveId);
        }

        public static TogglePassiveMessage decode(FriendlyByteBuf buffer) {
            return new TogglePassiveMessage(buffer.readUtf());
        }

        public static void handle(TogglePassiveMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null) {
                    return;
                }
                ResourceLocation id = ResourceLocation.tryParse(message.passiveId());
                if (id != null) {
                    PassiveSelection.toggle(player, id);
                }
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildSnapshot(player));
            });
            context.setPacketHandled(true);
        }
    }

    public record SnapshotMessage(List<TagLine> tags, List<MasteryLine> masteries, List<PassiveLine> passives,
                                  int passiveSlotsUsed, int passiveSlotsLimit) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(tags.size());
            for (TagLine tag : tags) {
                buffer.writeUtf(tag.tagId());
                buffer.writeVarInt(tag.count());
                buffer.writeVarInt(tag.tiers().size());
                for (TierLine tier : tag.tiers()) {
                    buffer.writeVarInt(tier.threshold());
                    buffer.writeBoolean(tier.reached());
                    buffer.writeVarInt(tier.effectJson().size());
                    for (String json : tier.effectJson()) {
                        buffer.writeUtf(json, 32767);
                    }
                }
            }
            buffer.writeVarInt(masteries.size());
            for (MasteryLine mastery : masteries) {
                buffer.writeUtf(mastery.tagId());
                buffer.writeDouble(mastery.points());
                buffer.writeVarInt(mastery.level());
                buffer.writeVarInt(mastery.maxLevel());
                buffer.writeDouble(mastery.nextThreshold());
            }
            buffer.writeVarInt(passives.size());
            for (PassiveLine passive : passives) {
                buffer.writeUtf(passive.id());
                buffer.writeUtf(passive.tagId());
                buffer.writeVarInt(passive.level());
                buffer.writeBoolean(passive.unlocked());
                buffer.writeBoolean(passive.equipped());
                buffer.writeBoolean(passive.active());
                buffer.writeVarInt(passive.effectJson().size());
                for (String json : passive.effectJson()) {
                    buffer.writeUtf(json, 32767);
                }
            }
            buffer.writeVarInt(passiveSlotsUsed);
            buffer.writeVarInt(passiveSlotsLimit);
        }

        public static SnapshotMessage decode(FriendlyByteBuf buffer) {
            int tagCount = buffer.readVarInt();
            List<TagLine> tags = new ArrayList<>(tagCount);
            for (int i = 0; i < tagCount; i++) {
                String tagId = buffer.readUtf();
                int count = buffer.readVarInt();
                int tierCount = buffer.readVarInt();
                List<TierLine> tiers = new ArrayList<>(tierCount);
                for (int j = 0; j < tierCount; j++) {
                    int threshold = buffer.readVarInt();
                    boolean reached = buffer.readBoolean();
                    int effectCount = buffer.readVarInt();
                    List<String> effects = new ArrayList<>(effectCount);
                    for (int k = 0; k < effectCount; k++) {
                        effects.add(buffer.readUtf(32767));
                    }
                    tiers.add(new TierLine(threshold, reached, List.copyOf(effects)));
                }
                tags.add(new TagLine(tagId, count, List.copyOf(tiers)));
            }
            int masteryCount = buffer.readVarInt();
            List<MasteryLine> masteries = new ArrayList<>(masteryCount);
            for (int i = 0; i < masteryCount; i++) {
                masteries.add(new MasteryLine(buffer.readUtf(), buffer.readDouble(), buffer.readVarInt(),
                        buffer.readVarInt(), buffer.readDouble()));
            }
            int passiveCount = buffer.readVarInt();
            List<PassiveLine> passives = new ArrayList<>(passiveCount);
            for (int i = 0; i < passiveCount; i++) {
                String id = buffer.readUtf();
                String tagId = buffer.readUtf();
                int level = buffer.readVarInt();
                boolean unlocked = buffer.readBoolean();
                boolean equipped = buffer.readBoolean();
                boolean active = buffer.readBoolean();
                int effectCount = buffer.readVarInt();
                List<String> effects = new ArrayList<>(effectCount);
                for (int j = 0; j < effectCount; j++) {
                    effects.add(buffer.readUtf(32767));
                }
                passives.add(new PassiveLine(id, tagId, level, unlocked, equipped, active,
                        List.copyOf(effects)));
            }
            int slotsUsed = buffer.readVarInt();
            int slotsLimit = buffer.readVarInt();
            return new SnapshotMessage(List.copyOf(tags), List.copyOf(masteries), List.copyOf(passives),
                    slotsUsed, slotsLimit);
        }

        public static void handle(SnapshotMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.CharacterInfoClientState.accept(
                            new Snapshot(message.tags(), message.masteries(), message.passives(),
                                    message.passiveSlotsUsed(), message.passiveSlotsLimit()))));
            context.setPacketHandled(true);
        }
    }

    /** 在模组构造期间注册请求、快照与被动切换消息。 */
    public static void register() {
        CHANNEL.registerMessage(0, RequestMessage.class, RequestMessage::encode, RequestMessage::decode,
                RequestMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, SnapshotMessage.class, SnapshotMessage::encode, SnapshotMessage::decode,
                SnapshotMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, TogglePassiveMessage.class, TogglePassiveMessage::encode,
                TogglePassiveMessage::decode, TogglePassiveMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    /** 客户端请求当前角色信息快照。 */
    public static void requestSnapshot() {
        CHANNEL.sendToServer(new RequestMessage());
    }

    /** 客户端请求切换某被动的装配状态。 */
    public static void togglePassive(ResourceLocation passiveId) {
        CHANNEL.sendToServer(new TogglePassiveMessage(passiveId.toString()));
    }

    private static SnapshotMessage buildSnapshot(ServerPlayer player) {
        Map<TagKey<Item>, Integer> counts = TagTracker.getCounts(player);
        List<TagLine> lines = new ArrayList<>();
        TagThresholds.tables().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(tableEntry -> {
                    ResourceLocation tagId = tableEntry.getKey();
                    int count = counts.getOrDefault(TagKey.create(Registries.ITEM, tagId), 0);
                    if (count <= 0) {
                        return;
                    }
                    List<TierLine> tiers = tableEntry.getValue().thresholds().entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .map(thresholdEntry -> new TierLine(
                                    thresholdEntry.getKey(),
                                    count >= thresholdEntry.getKey(),
                                    thresholdEntry.getValue().stream()
                                            .map(effect -> Component.Serializer.toJson(
                                                    EffectDescription.describe(effect)))
                                            .toList()))
                            .toList();
                    lines.add(new TagLine(tagId.toString(), count, tiers));
                });

        List<MasteryLine> masteries = new ArrayList<>();
        ProficiencyTables.tables().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    ResourceLocation schoolId = entry.getKey();
                    ProficiencyTable table = entry.getValue();
                    double points = ProficiencyManager.getPoints(player, schoolId);
                    int level = table.levelForPoints(points);
                    masteries.add(new MasteryLine(schoolId.toString(), points, level, table.maxLevel(),
                            table.nextThreshold(level)));
                });

        MinecraftServer server = player.getServer();
        List<ResourceLocation> equipped = server == null
                ? List.of()
                : PlayerProgressData.get(server).getEquippedPassives(player.getUUID());
        List<PassiveLine> passives = new ArrayList<>();
        PassiveCatalog.all().entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<ResourceLocation, PassiveDefinition> entry) ->
                                entry.getValue().tag())
                        .thenComparingInt(entry -> entry.getValue().level())
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> {
                    ResourceLocation passiveId = entry.getKey();
                    PassiveDefinition definition = entry.getValue();
                    boolean unlocked = PassiveEffects.isUnlocked(player, definition);
                    boolean isEquipped = equipped.contains(passiveId);
                    boolean active = isEquipped && unlocked && PassiveEffects.conditionMet(player, definition);
                    List<String> effectJson = definition.effects().stream()
                            .map(effect -> Component.Serializer.toJson(EffectDescription.describe(effect)))
                            .toList();
                    passives.add(new PassiveLine(passiveId.toString(), definition.tag().toString(),
                            definition.level(), unlocked, isEquipped, active, effectJson));
                });

        return new SnapshotMessage(List.copyOf(lines), List.copyOf(masteries), List.copyOf(passives),
                equipped.size(), PassiveSelection.slotLimit());
    }
}
