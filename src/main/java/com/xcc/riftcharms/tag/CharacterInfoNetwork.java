package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.AttributeOperation;
import com.xcc.riftcharms.data.RuleType;
import com.xcc.riftcharms.data.ThresholdEffect;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 角色信息面板的数据同步（roadmap P0-T12）：
 * 客户端打开面板时请求，服务端根据 TagTracker / TagThresholds 生成羁绊快照并回发。
 */
public final class CharacterInfoNetwork {

    private static final String PROTOCOL_VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "character_info"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private CharacterInfoNetwork() {
    }

    public record TierLine(int threshold, boolean reached, List<String> effectJson) {
    }

    public record TagLine(String tagId, int count, List<TierLine> tiers) {
    }

    public record Snapshot(List<TagLine> tags) {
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

    public record SnapshotMessage(List<TagLine> tags) {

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
            return new SnapshotMessage(List.copyOf(tags));
        }

        public static void handle(SnapshotMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.CharacterInfoClientState.accept(
                            new Snapshot(message.tags()))));
            context.setPacketHandled(true);
        }
    }

    /** 在模组构造期间注册请求与快照消息。 */
    public static void register() {
        CHANNEL.registerMessage(0, RequestMessage.class, RequestMessage::encode, RequestMessage::decode,
                RequestMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, SnapshotMessage.class, SnapshotMessage::encode, SnapshotMessage::decode,
                SnapshotMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** 客户端请求当前角色信息快照。 */
    public static void requestSnapshot() {
        CHANNEL.sendToServer(new RequestMessage());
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
                                            .map(effect -> Component.Serializer.toJson(describeEffect(effect)))
                                            .toList()))
                            .toList();
                    lines.add(new TagLine(tagId.toString(), count, tiers));
                });
        return new SnapshotMessage(List.copyOf(lines));
    }

    private static Component describeEffect(ThresholdEffect effect) {
        if (effect instanceof ThresholdEffect.Attribute attribute) {
            return Component.translatable("screen.riftcharms.effect.attribute",
                    attributeName(attribute.attribute()),
                    formatModifier(attribute.amount(), attribute.operation()));
        }
        if (effect instanceof ThresholdEffect.Condition condition) {
            return Component.translatable("screen.riftcharms.effect.on_damaged",
                    attributeName(condition.attribute()),
                    formatModifier(condition.amount(), condition.operation()),
                    plainNumber(condition.durationTicks() / 20.0));
        }
        if (effect instanceof ThresholdEffect.Rule rule) {
            if (rule.rule() == RuleType.DISABLE_SHIELD) {
                return Component.translatable("screen.riftcharms.effect.disable_shield");
            }
            if (rule.rule() == RuleType.DAMAGE_TAKEN_MULTIPLIER) {
                return Component.translatable("screen.riftcharms.effect.damage_taken_multiplier",
                        plainNumber(rule.amount()));
            }
        }
        return Component.literal(effect.toString());
    }

    private static Component attributeName(ResourceLocation attributeId) {
        Attribute attribute = BuiltInRegistries.ATTRIBUTE.get(attributeId);
        return attribute == null
                ? Component.literal(attributeId.toString())
                : Component.translatable(attribute.getDescriptionId());
    }

    private static String formatModifier(double amount, AttributeOperation operation) {
        if (operation == AttributeOperation.ADDITION) {
            return signedNumber(amount);
        }
        return signedNumber(amount * 100.0) + "%";
    }

    private static String signedNumber(double value) {
        String text = plainNumber(value);
        return value >= 0 ? "+" + text : text;
    }

    private static String plainNumber(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
