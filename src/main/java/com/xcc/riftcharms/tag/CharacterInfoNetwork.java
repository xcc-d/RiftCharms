package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.affix.ActiveSkillCatalog;
import com.xcc.riftcharms.affix.ActiveSkillSelection;
import com.xcc.riftcharms.affix.PassiveCatalog;
import com.xcc.riftcharms.affix.PassiveEffects;
import com.xcc.riftcharms.affix.PassiveSelection;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.ProficiencyManager;
import com.xcc.riftcharms.affix.ProficiencyTables;
import com.xcc.riftcharms.affix.SkillPresets;
import com.xcc.riftcharms.data.ActiveSkillDefinition;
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
 * 客户端打开面板或操作技能时请求，服务端生成当前快照并回发。
 */
public final class CharacterInfoNetwork {

    private static final String PROTOCOL_VERSION = "5";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "character_info"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private CharacterInfoNetwork() {
    }

    public record TierLine(int threshold, boolean reached, List<String> effectJson) {
    }

    public record TagLine(String tagId, int count, List<TierLine> tiers) {
    }

    public record MasteryLine(String trackId, int points, int level, int maxLevel,
                              int nextThreshold, int levelFloor) {
    }

    public record PassiveLine(String id, String proficiency, int level, int requiredRiftLevel,
                              boolean unlocked, boolean equipped,
                              boolean active, List<String> effectJson) {
    }

    public record ActiveSkillLine(String id, String proficiency, int level, int requiredRiftLevel,
                                  int cooldownTicks, boolean unlocked, boolean equipped) {
    }

    public record PresetLine(int id, String name, List<String> passives, List<String> actives) {
    }

    public record Snapshot(List<TagLine> tags, List<MasteryLine> masteries, List<PassiveLine> passives,
                           List<ActiveSkillLine> activeSkills, List<PresetLine> presets,
                           int passiveSlotsUsed, int passiveSlotsLimit,
                           int activeSlotsUsed, int activeSlotsLimit, int riftLevel) {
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

    public record SkillActionMessage(String kind, String id) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(kind);
            buffer.writeUtf(id);
        }

        public static SkillActionMessage decode(FriendlyByteBuf buffer) {
            return new SkillActionMessage(buffer.readUtf(), buffer.readUtf());
        }

        public static void handle(SkillActionMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null) {
                    return;
                }
                ResourceLocation id = ResourceLocation.tryParse(message.id());
                if (com.xcc.riftcharms.dungeon.DungeonManager.isInDungeon(player)) {
                    player.displayClientMessage(Component.translatable("command.riftcharms.skill.fail.locked"), true);
                } else if (id != null) {
                    if ("passive".equals(message.kind())) {
                        PassiveSelection.toggle(player, id);
                    } else if ("active".equals(message.kind())) {
                        ActiveSkillSelection.toggle(player, id);
                    }
                }
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildSnapshot(player));
            });
            context.setPacketHandled(true);
        }
    }

    public record PresetSaveMessage(String name) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(name, SkillPresets.MAX_NAME_LENGTH * 4);
        }

        public static PresetSaveMessage decode(FriendlyByteBuf buffer) {
            return new PresetSaveMessage(buffer.readUtf(SkillPresets.MAX_NAME_LENGTH * 4));
        }

        public static void handle(PresetSaveMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null) {
                    return;
                }
                SkillPresets.save(player, message.name());
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildSnapshot(player));
            });
            context.setPacketHandled(true);
        }
    }

    public record PresetLoadMessage(int presetId) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(presetId);
        }

        public static PresetLoadMessage decode(FriendlyByteBuf buffer) {
            return new PresetLoadMessage(buffer.readVarInt());
        }

        public static void handle(PresetLoadMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null) {
                    return;
                }
                SkillPresets.load(player, message.presetId());
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildSnapshot(player));
            });
            context.setPacketHandled(true);
        }
    }

    public record PresetDeleteMessage(int presetId) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(presetId);
        }

        public static PresetDeleteMessage decode(FriendlyByteBuf buffer) {
            return new PresetDeleteMessage(buffer.readVarInt());
        }

        public static void handle(PresetDeleteMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null) {
                    return;
                }
                SkillPresets.delete(player, message.presetId());
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildSnapshot(player));
            });
            context.setPacketHandled(true);
        }
    }

    public record SnapshotMessage(List<TagLine> tags, List<MasteryLine> masteries, List<PassiveLine> passives,
                                  List<ActiveSkillLine> activeSkills, List<PresetLine> presets,
                                  int passiveSlotsUsed, int passiveSlotsLimit,
                                  int activeSlotsUsed, int activeSlotsLimit, int riftLevel) {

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
                buffer.writeUtf(mastery.trackId());
                buffer.writeVarInt(mastery.points());
                buffer.writeVarInt(mastery.level());
                buffer.writeVarInt(mastery.maxLevel());
                buffer.writeInt(mastery.nextThreshold());
                buffer.writeInt(mastery.levelFloor());
            }
            buffer.writeVarInt(passives.size());
            for (PassiveLine passive : passives) {
                buffer.writeUtf(passive.id());
                buffer.writeUtf(passive.proficiency());
                buffer.writeVarInt(passive.level());
                buffer.writeVarInt(passive.requiredRiftLevel());
                buffer.writeBoolean(passive.unlocked());
                buffer.writeBoolean(passive.equipped());
                buffer.writeBoolean(passive.active());
                buffer.writeVarInt(passive.effectJson().size());
                for (String json : passive.effectJson()) {
                    buffer.writeUtf(json, 32767);
                }
            }
            buffer.writeVarInt(activeSkills.size());
            for (ActiveSkillLine skill : activeSkills) {
                buffer.writeUtf(skill.id());
                buffer.writeUtf(skill.proficiency());
                buffer.writeVarInt(skill.level());
                buffer.writeVarInt(skill.requiredRiftLevel());
                buffer.writeVarInt(skill.cooldownTicks());
                buffer.writeBoolean(skill.unlocked());
                buffer.writeBoolean(skill.equipped());
            }
            buffer.writeVarInt(presets.size());
            for (PresetLine preset : presets) {
                buffer.writeVarInt(preset.id());
                buffer.writeUtf(preset.name(), SkillPresets.MAX_NAME_LENGTH * 4);
                buffer.writeVarInt(preset.passives().size());
                for (String passive : preset.passives()) {
                    buffer.writeUtf(passive);
                }
                buffer.writeVarInt(preset.actives().size());
                for (String active : preset.actives()) {
                    buffer.writeUtf(active);
                }
            }
            buffer.writeVarInt(passiveSlotsUsed);
            buffer.writeVarInt(passiveSlotsLimit);
            buffer.writeVarInt(activeSlotsUsed);
            buffer.writeVarInt(activeSlotsLimit);
            buffer.writeVarInt(riftLevel);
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
                masteries.add(new MasteryLine(buffer.readUtf(), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readVarInt(), buffer.readInt(), buffer.readInt()));
            }
            int passiveCount = buffer.readVarInt();
            List<PassiveLine> passives = new ArrayList<>(passiveCount);
            for (int i = 0; i < passiveCount; i++) {
                String id = buffer.readUtf();
                String proficiency = buffer.readUtf();
                int level = buffer.readVarInt();
                int requiredRiftLevel = buffer.readVarInt();
                boolean unlocked = buffer.readBoolean();
                boolean equipped = buffer.readBoolean();
                boolean active = buffer.readBoolean();
                int effectCount = buffer.readVarInt();
                List<String> effects = new ArrayList<>(effectCount);
                for (int j = 0; j < effectCount; j++) {
                    effects.add(buffer.readUtf(32767));
                }
                passives.add(new PassiveLine(id, proficiency, level, requiredRiftLevel, unlocked, equipped, active,
                        List.copyOf(effects)));
            }
            int activeCount = buffer.readVarInt();
            List<ActiveSkillLine> activeSkills = new ArrayList<>(activeCount);
            for (int i = 0; i < activeCount; i++) {
                activeSkills.add(new ActiveSkillLine(buffer.readUtf(), buffer.readUtf(), buffer.readVarInt(),
                        buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean()));
            }
            int presetCount = buffer.readVarInt();
            List<PresetLine> presets = new ArrayList<>(presetCount);
            for (int i = 0; i < presetCount; i++) {
                int id = buffer.readVarInt();
                String name = buffer.readUtf(SkillPresets.MAX_NAME_LENGTH * 4);
                int presetPassiveCount = buffer.readVarInt();
                List<String> passiveIds = new ArrayList<>(presetPassiveCount);
                for (int j = 0; j < presetPassiveCount; j++) {
                    passiveIds.add(buffer.readUtf());
                }
                int presetActiveCount = buffer.readVarInt();
                List<String> activeIds = new ArrayList<>(presetActiveCount);
                for (int j = 0; j < presetActiveCount; j++) {
                    activeIds.add(buffer.readUtf());
                }
                presets.add(new PresetLine(id, name, List.copyOf(passiveIds), List.copyOf(activeIds)));
            }
            int passiveUsed = buffer.readVarInt();
            int passiveLimit = buffer.readVarInt();
            int activeUsed = buffer.readVarInt();
            int activeLimit = buffer.readVarInt();
            int riftLevel = buffer.readVarInt();
            return new SnapshotMessage(List.copyOf(tags), List.copyOf(masteries), List.copyOf(passives),
                    List.copyOf(activeSkills), List.copyOf(presets),
                    passiveUsed, passiveLimit, activeUsed, activeLimit, riftLevel);
        }

        public static void handle(SnapshotMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.CharacterInfoClientState.accept(
                            new Snapshot(message.tags(), message.masteries(), message.passives(),
                                    message.activeSkills(), message.presets(),
                                    message.passiveSlotsUsed(), message.passiveSlotsLimit(),
                                    message.activeSlotsUsed(), message.activeSlotsLimit(),
                                    message.riftLevel()))));
            context.setPacketHandled(true);
        }
    }

    /** 在模组构造期间注册请求、快照、技能操作与预设操作消息。 */
    public static void register() {
        CHANNEL.registerMessage(0, RequestMessage.class, RequestMessage::encode, RequestMessage::decode,
                RequestMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, SnapshotMessage.class, SnapshotMessage::encode, SnapshotMessage::decode,
                SnapshotMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, SkillActionMessage.class, SkillActionMessage::encode,
                SkillActionMessage::decode, SkillActionMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(3, PresetSaveMessage.class, PresetSaveMessage::encode,
                PresetSaveMessage::decode, PresetSaveMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(4, PresetLoadMessage.class, PresetLoadMessage::encode,
                PresetLoadMessage::decode, PresetLoadMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(5, PresetDeleteMessage.class, PresetDeleteMessage::encode,
                PresetDeleteMessage::decode, PresetDeleteMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    /** 客户端请求当前角色信息快照。 */
    public static void requestSnapshot() {
        CHANNEL.sendToServer(new RequestMessage());
    }

    public static void togglePassive(ResourceLocation passiveId) {
        CHANNEL.sendToServer(new SkillActionMessage("passive", passiveId.toString()));
    }

    public static void toggleActive(ResourceLocation activeId) {
        CHANNEL.sendToServer(new SkillActionMessage("active", activeId.toString()));
    }

    public static void savePreset(String name) {
        CHANNEL.sendToServer(new PresetSaveMessage(name));
    }

    public static void loadPreset(int presetId) {
        CHANNEL.sendToServer(new PresetLoadMessage(presetId));
    }

    public static void deletePreset(int presetId) {
        CHANNEL.sendToServer(new PresetDeleteMessage(presetId));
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
                    ResourceLocation trackId = entry.getKey();
                    ProficiencyTable table = entry.getValue();
                    int points = ProficiencyManager.getPoints(player, trackId);
                    int level = table.levelForPoints(points);
                    masteries.add(new MasteryLine(trackId.toString(), points, level, table.maxLevel(),
                            table.nextThreshold(level), table.levelFloor(level)));
                });

        MinecraftServer server = player.getServer();
        PlayerProgressData progress = server == null ? null : PlayerProgressData.get(server);
        List<ResourceLocation> equippedPassives = progress == null
                ? List.of()
                : progress.getEquippedPassives(player.getUUID());
        List<ResourceLocation> equippedActives = progress == null
                ? List.of()
                : progress.getEquippedActives(player.getUUID());

        List<PassiveLine> passives = new ArrayList<>();
        PassiveCatalog.all().entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<ResourceLocation, PassiveDefinition> entry) ->
                                entry.getValue().proficiency())
                        .thenComparingInt(entry -> entry.getValue().level())
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> {
                    ResourceLocation passiveId = entry.getKey();
                    PassiveDefinition definition = entry.getValue();
                    boolean unlocked = PassiveEffects.isUnlocked(player, definition);
                    boolean isEquipped = equippedPassives.contains(passiveId);
                    List<String> effectJson = definition.effects().stream()
                            .map(effect -> Component.Serializer.toJson(EffectDescription.describe(effect)))
                            .toList();
                    passives.add(new PassiveLine(passiveId.toString(), definition.proficiency().toString(),
                            definition.level(), definition.requiredRiftLevel(), unlocked, isEquipped,
                            isEquipped && unlocked, effectJson));
                });

        List<ActiveSkillLine> activeSkills = new ArrayList<>();
        ActiveSkillCatalog.all().entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<ResourceLocation, ActiveSkillDefinition> entry) ->
                                entry.getValue().proficiency())
                        .thenComparingInt(entry -> entry.getValue().level())
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> {
                    ResourceLocation skillId = entry.getKey();
                    ActiveSkillDefinition definition = entry.getValue();
                    activeSkills.add(new ActiveSkillLine(skillId.toString(),
                            definition.proficiency().toString(), definition.level(),
                            definition.requiredRiftLevel(), definition.cooldownTicks(),
                            ActiveSkillSelection.isUnlocked(player, definition),
                            equippedActives.contains(skillId)));
                });

        List<PresetLine> presets = new ArrayList<>();
        if (progress != null) {
            for (PlayerProgressData.SkillPreset preset : progress.getPresets(player.getUUID())) {
                presets.add(new PresetLine(
                        preset.id(),
                        preset.name(),
                        preset.loadout().passives().stream().map(ResourceLocation::toString).toList(),
                        preset.loadout().actives().stream().map(ResourceLocation::toString).toList()));
            }
        }

        int riftLevel = progress == null ? 1 : progress.getRiftLevel(player.getUUID());
        return new SnapshotMessage(List.copyOf(lines), List.copyOf(masteries), List.copyOf(passives),
                List.copyOf(activeSkills), List.copyOf(presets),
                equippedPassives.size(), PassiveSelection.slotLimit(player),
                equippedActives.size(), ActiveSkillSelection.slotLimit(player), riftLevel);
    }
}
