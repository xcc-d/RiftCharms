package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** 副本入场、战利品结算与放弃等网络消息。 */
public final class DungeonNetwork {

    private static final String PROTOCOL_VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "dungeon"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private DungeonNetwork() {
    }

    public record LootLine(String itemId, int count) {
    }

    public record OpenEntryMessage(String dungeonId, int recommendedLevel, List<String> difficulties) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(dungeonId);
            buffer.writeVarInt(recommendedLevel);
            buffer.writeVarInt(difficulties.size());
            for (String difficulty : difficulties) {
                buffer.writeUtf(difficulty);
            }
        }

        public static OpenEntryMessage decode(FriendlyByteBuf buffer) {
            String dungeonId = buffer.readUtf();
            int recommended = buffer.readVarInt();
            int count = buffer.readVarInt();
            List<String> difficulties = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                difficulties.add(buffer.readUtf());
            }
            return new OpenEntryMessage(dungeonId, recommended, List.copyOf(difficulties));
        }

        public static void handle(OpenEntryMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.DungeonClientHooks.openEntry(
                            message.dungeonId(), message.recommendedLevel(), message.difficulties())));
            context.setPacketHandled(true);
        }
    }

    public record EnterDungeonMessage(String difficulty, List<UUID> members) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(difficulty);
            buffer.writeVarInt(members.size());
            for (UUID member : members) {
                buffer.writeUUID(member);
            }
        }

        public static EnterDungeonMessage decode(FriendlyByteBuf buffer) {
            String difficulty = buffer.readUtf();
            int count = buffer.readVarInt();
            List<UUID> members = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                members.add(buffer.readUUID());
            }
            return new EnterDungeonMessage(difficulty, List.copyOf(members));
        }

        public static void handle(EnterDungeonMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                MinecraftServer server = player == null ? null : player.getServer();
                if (player != null && server != null) {
                    DungeonManager.startDungeon(server, player, message.difficulty(), message.members());
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record LootResultMessage(List<LootLine> loot) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(loot.size());
            for (LootLine line : loot) {
                buffer.writeUtf(line.itemId());
                buffer.writeVarInt(line.count());
            }
        }

        public static LootResultMessage decode(FriendlyByteBuf buffer) {
            int size = buffer.readVarInt();
            List<LootLine> loot = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                loot.add(new LootLine(buffer.readUtf(), buffer.readVarInt()));
            }
            return new LootResultMessage(List.copyOf(loot));
        }

        public static void handle(LootResultMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.DungeonClientHooks.openLoot(message.loot())));
            context.setPacketHandled(true);
        }
    }

    public record AbandonMessage() {
        public void encode(FriendlyByteBuf buffer) {
        }

        public static AbandonMessage decode(FriendlyByteBuf buffer) {
            return new AbandonMessage();
        }

        public static void handle(AbandonMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.getServer() != null) {
                    DungeonManager.abandon(player.getServer(), player);
                }
            });
            context.setPacketHandled(true);
        }
    }

    public static void register() {
        CHANNEL.registerMessage(0, OpenEntryMessage.class, OpenEntryMessage::encode, OpenEntryMessage::decode,
                OpenEntryMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, EnterDungeonMessage.class, EnterDungeonMessage::encode,
                EnterDungeonMessage::decode, EnterDungeonMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, LootResultMessage.class, LootResultMessage::encode, LootResultMessage::decode,
                LootResultMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, AbandonMessage.class, AbandonMessage::encode, AbandonMessage::decode,
                AbandonMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void openEntryScreen(ServerPlayer player) {
        DungeonCatalog.DungeonDef definition = DungeonCatalog.dungeon(DungeonManager.DEFAULT_DUNGEON);
        if (definition == null) {
            player.displayClientMessage(Component.translatable("message.riftcharms.dungeon.data_missing"), false);
            return;
        }
        List<String> difficulties = new ArrayList<>(definition.difficulties().keySet());
        difficulties.sort(String::compareTo);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new OpenEntryMessage(definition.id().toString(), definition.recommendedLevel(), difficulties));
    }

    public static void sendEnter(String difficulty, List<UUID> members) {
        CHANNEL.sendToServer(new EnterDungeonMessage(difficulty, members));
    }

    public static void sendAbandon() {
        CHANNEL.sendToServer(new AbandonMessage());
    }

    public static void sendLootResult(ServerPlayer player, List<ItemStack> stacks) {
        List<LootLine> lines = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
            lines.add(new LootLine(id.toString(), stack.getCount()));
        }
        if (!lines.isEmpty()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LootResultMessage(List.copyOf(lines)));
        }
    }
}
