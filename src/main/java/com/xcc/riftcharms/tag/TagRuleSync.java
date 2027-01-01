package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.RuleType;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 6 件档规则状态同步：服务端在规则集合变化时通知客户端，
 * 客户端据此在被禁盾牌时也不播放举盾动作（roadmap P0-T04）。
 */
public final class TagRuleSync {

    private static final String PROTOCOL_VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "rule_sync"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);
    private static final Map<UUID, Integer> LAST_SENT = new ConcurrentHashMap<>();
    private static volatile int clientRuleMask;

    private TagRuleSync() {
    }

    /** 在模组构造期间注册网络通道。 */
    public static void register() {
        CHANNEL.registerMessage(0, RuleMaskMessage.class, RuleMaskMessage::encode, RuleMaskMessage::decode,
                RuleMaskMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** 向玩家同步当前生效规则位掩码；未变化时不发包。 */
    public static void sync(ServerPlayer player, int mask) {
        Integer previous = LAST_SENT.put(player.getUUID(), mask);
        if (previous == null || previous != mask) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new RuleMaskMessage(mask));
        }
    }

    /** 玩家退出时清理同步缓存，下次登录会重新下发。 */
    public static void reset(UUID playerId) {
        LAST_SENT.remove(playerId);
    }

    /** 客户端查询某规则是否生效。 */
    public static boolean isActiveOnClient(RuleType rule) {
        return (clientRuleMask & (1 << rule.ordinal())) != 0;
    }

    public record RuleMaskMessage(int mask) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(mask);
        }

        public static RuleMaskMessage decode(FriendlyByteBuf buffer) {
            return new RuleMaskMessage(buffer.readVarInt());
        }

        public static void handle(RuleMaskMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> clientRuleMask = message.mask());
            context.setPacketHandled(true);
        }
    }
}
