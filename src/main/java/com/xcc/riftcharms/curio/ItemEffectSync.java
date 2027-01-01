package com.xcc.riftcharms.curio;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.EffectDescription;
import java.util.ArrayList;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 饰品专属效果文本同步：服务端把已加载的 item_effects 表描述下发给客户端，
 * 供物品栏悬停提示展示（design D9.5，roadmap P0-T13）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ItemEffectSync {

    private static final String PROTOCOL_VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "item_effects"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private static volatile boolean dirty;

    private ItemEffectSync() {
    }

    public record ItemEntry(String itemId, List<String> effectJson) {
    }

    public record ItemEffectsMessage(List<ItemEntry> entries) {

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(entries.size());
            for (ItemEntry entry : entries) {
                buffer.writeUtf(entry.itemId());
                buffer.writeVarInt(entry.effectJson().size());
                for (String json : entry.effectJson()) {
                    buffer.writeUtf(json, 32767);
                }
            }
        }

        public static ItemEffectsMessage decode(FriendlyByteBuf buffer) {
            int entryCount = buffer.readVarInt();
            List<ItemEntry> entries = new ArrayList<>(entryCount);
            for (int i = 0; i < entryCount; i++) {
                String itemId = buffer.readUtf();
                int effectCount = buffer.readVarInt();
                List<String> effects = new ArrayList<>(effectCount);
                for (int j = 0; j < effectCount; j++) {
                    effects.add(buffer.readUtf(32767));
                }
                entries.add(new ItemEntry(itemId, List.copyOf(effects)));
            }
            return new ItemEffectsMessage(List.copyOf(entries));
        }

        public static void handle(ItemEffectsMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.ItemEffectClientState.accept(message.entries())));
            context.setPacketHandled(true);
        }
    }

    /** 在模组构造期间注册同步通道。 */
    public static void register() {
        CHANNEL.registerMessage(0, ItemEffectsMessage.class, ItemEffectsMessage::encode,
                ItemEffectsMessage::decode, ItemEffectsMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** 数据重载完成后标记需要向在线玩家重发。 */
    public static void markDirty() {
        dirty = true;
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            send(player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !dirty) {
            return;
        }
        dirty = false;
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            send(player);
        }
    }

    private static void send(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildMessage());
    }

    private static ItemEffectsMessage buildMessage() {
        List<ItemEntry> entries = new ArrayList<>();
        ItemEffects.tables().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(tableEntry -> {
                    List<String> lines = tableEntry.getValue().effects().stream()
                            .map(effect -> Component.Serializer.toJson(EffectDescription.describe(effect)))
                            .toList();
                    entries.add(new ItemEntry(tableEntry.getKey().toString(), lines));
                });
        return new ItemEffectsMessage(List.copyOf(entries));
    }
}
