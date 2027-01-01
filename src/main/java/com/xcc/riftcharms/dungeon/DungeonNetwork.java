package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** 副本组队邀请、入场、战利品结算与放弃等网络消息（协议版本 5）。 */
public final class DungeonNetwork {

    private static final String PROTOCOL_VERSION = "5";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RiftCharms.MODID, "dungeon"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private DungeonNetwork() {
    }

    public record LootLine(String itemId, int count) {
    }

    public record MemberLine(String name, String status) {
    }

    public record PartyLobbyMessage(String dungeonId, int recommendedLevel, List<String> difficulties,
                                    int secondsLeft, List<MemberLine> members) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(dungeonId);
            buffer.writeVarInt(recommendedLevel);
            buffer.writeVarInt(difficulties.size());
            for (String difficulty : difficulties) {
                buffer.writeUtf(difficulty);
            }
            buffer.writeVarInt(secondsLeft);
            buffer.writeVarInt(members.size());
            for (MemberLine line : members) {
                buffer.writeUtf(line.name());
                buffer.writeUtf(line.status());
            }
        }

        public static PartyLobbyMessage decode(FriendlyByteBuf buffer) {
            String dungeonId = buffer.readUtf();
            int recommended = buffer.readVarInt();
            int count = buffer.readVarInt();
            List<String> difficulties = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                difficulties.add(buffer.readUtf());
            }
            int secondsLeft = buffer.readVarInt();
            int memberCount = buffer.readVarInt();
            List<MemberLine> members = new ArrayList<>(memberCount);
            for (int i = 0; i < memberCount; i++) {
                members.add(new MemberLine(buffer.readUtf(), buffer.readUtf()));
            }
            return new PartyLobbyMessage(dungeonId, recommended, List.copyOf(difficulties), secondsLeft,
                    List.copyOf(members));
        }

        public static void handle(PartyLobbyMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.DungeonClientHooks.openPartyLobby(
                            message.dungeonId(), message.recommendedLevel(), message.difficulties(),
                            message.secondsLeft(), message.members())));
            context.setPacketHandled(true);
        }
    }

    public record EnterDungeonMessage(String difficulty) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(difficulty);
        }

        public static EnterDungeonMessage decode(FriendlyByteBuf buffer) {
            return new EnterDungeonMessage(buffer.readUtf());
        }

        public static void handle(EnterDungeonMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.getServer() != null) {
                    DungeonManager.startParty(player.getServer(), player, message.difficulty());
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

    public record InvitePromptMessage(String inviterName, String dungeonId, int secondsLeft, String status) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(inviterName);
            buffer.writeUtf(dungeonId);
            buffer.writeVarInt(secondsLeft);
            buffer.writeUtf(status);
        }

        public static InvitePromptMessage decode(FriendlyByteBuf buffer) {
            return new InvitePromptMessage(buffer.readUtf(), buffer.readUtf(), buffer.readVarInt(),
                    buffer.readUtf());
        }

        public static void handle(InvitePromptMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.DungeonClientHooks.handleInvitePrompt(
                            message.inviterName(), message.dungeonId(), message.secondsLeft(), message.status())));
            context.setPacketHandled(true);
        }
    }

    public record InviteResponseMessage(boolean ready) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeBoolean(ready);
        }

        public static InviteResponseMessage decode(FriendlyByteBuf buffer) {
            return new InviteResponseMessage(buffer.readBoolean());
        }

        public static void handle(InviteResponseMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.getServer() != null) {
                    DungeonManager.handleInviteResponse(player.getServer(), player, message.ready());
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record CancelPartyMessage() {
        public void encode(FriendlyByteBuf buffer) {
        }

        public static CancelPartyMessage decode(FriendlyByteBuf buffer) {
            return new CancelPartyMessage();
        }

        public static void handle(CancelPartyMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.getServer() != null) {
                    DungeonManager.cancelParty(player.getServer(), player);
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record OpenBranchTrialMessage() {
        public void encode(FriendlyByteBuf buffer) {
        }

        public static OpenBranchTrialMessage decode(FriendlyByteBuf buffer) {
            return new OpenBranchTrialMessage();
        }

        public static void handle(OpenBranchTrialMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.DungeonClientHooks.openBranchTrial()));
            context.setPacketHandled(true);
        }
    }

    public record BranchTrialResponseMessage(boolean accept) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeBoolean(accept);
        }

        public static BranchTrialResponseMessage decode(FriendlyByteBuf buffer) {
            return new BranchTrialResponseMessage(buffer.readBoolean());
        }

        public static void handle(BranchTrialResponseMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.getServer() != null) {
                    DungeonManager.handleBranchTrialResponse(player.getServer(), player, message.accept());
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record DeathSettlementMessage(int exp, int deaths, int penaltyPercent) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(exp);
            buffer.writeVarInt(deaths);
            buffer.writeVarInt(penaltyPercent);
        }

        public static DeathSettlementMessage decode(FriendlyByteBuf buffer) {
            return new DeathSettlementMessage(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt());
        }

        public static void handle(DeathSettlementMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.DungeonClientHooks.openDeathSettlement(
                            message.exp(), message.deaths(), message.penaltyPercent())));
            context.setPacketHandled(true);
        }
    }

    public record DeathExitMessage() {
        public void encode(FriendlyByteBuf buffer) {
        }

        public static DeathExitMessage decode(FriendlyByteBuf buffer) {
            return new DeathExitMessage();
        }

        public static void handle(DeathExitMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.getServer() != null) {
                    DungeonManager.confirmDeathExit(player.getServer(), player);
                }
            });
            context.setPacketHandled(true);
        }
    }

    public record BossTelegraphMessage(String type, double x, double y, double z, float dirX, float dirZ,
                                       float radius, float length, float angleDegrees, int durationTicks) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(type);
            buffer.writeDouble(x);
            buffer.writeDouble(y);
            buffer.writeDouble(z);
            buffer.writeFloat(dirX);
            buffer.writeFloat(dirZ);
            buffer.writeFloat(radius);
            buffer.writeFloat(length);
            buffer.writeFloat(angleDegrees);
            buffer.writeVarInt(durationTicks);
        }

        public static BossTelegraphMessage decode(FriendlyByteBuf buffer) {
            return new BossTelegraphMessage(buffer.readUtf(), buffer.readDouble(), buffer.readDouble(),
                    buffer.readDouble(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readVarInt());
        }

        public static void handle(BossTelegraphMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.xcc.riftcharms.client.BossTelegraphClientState.accept(message)));
            context.setPacketHandled(true);
        }
    }

    public static void register() {
        CHANNEL.registerMessage(0, PartyLobbyMessage.class, PartyLobbyMessage::encode, PartyLobbyMessage::decode,
                PartyLobbyMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, EnterDungeonMessage.class, EnterDungeonMessage::encode,
                EnterDungeonMessage::decode, EnterDungeonMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, LootResultMessage.class, LootResultMessage::encode, LootResultMessage::decode,
                LootResultMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, AbandonMessage.class, AbandonMessage::encode, AbandonMessage::decode,
                AbandonMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(4, InvitePromptMessage.class, InvitePromptMessage::encode,
                InvitePromptMessage::decode, InvitePromptMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, InviteResponseMessage.class, InviteResponseMessage::encode,
                InviteResponseMessage::decode, InviteResponseMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(6, CancelPartyMessage.class, CancelPartyMessage::encode, CancelPartyMessage::decode,
                CancelPartyMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(7, OpenBranchTrialMessage.class, OpenBranchTrialMessage::encode,
                OpenBranchTrialMessage::decode, OpenBranchTrialMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(8, BranchTrialResponseMessage.class, BranchTrialResponseMessage::encode,
                BranchTrialResponseMessage::decode, BranchTrialResponseMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(9, BossTelegraphMessage.class, BossTelegraphMessage::encode,
                BossTelegraphMessage::decode, BossTelegraphMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(10, DeathSettlementMessage.class, DeathSettlementMessage::encode,
                DeathSettlementMessage::decode, DeathSettlementMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(11, DeathExitMessage.class, DeathExitMessage::encode,
                DeathExitMessage::decode, DeathExitMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendPartyLobby(ServerPlayer player, String dungeonId, int recommendedLevel,
                                      List<String> difficulties, int secondsLeft, List<MemberLine> members) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new PartyLobbyMessage(dungeonId, recommendedLevel,
                difficulties, secondsLeft, members));
    }

    public static void sendInvitePrompt(ServerPlayer player, String inviterName, String dungeonId,
                                        int secondsLeft, String status) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new InvitePromptMessage(inviterName, dungeonId, secondsLeft, status));
    }

    public static void sendInviteResponse(boolean ready) {
        CHANNEL.sendToServer(new InviteResponseMessage(ready));
    }

    public static void sendCancelParty() {
        CHANNEL.sendToServer(new CancelPartyMessage());
    }

    public static void sendBranchTrial(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new OpenBranchTrialMessage());
    }

    public static void sendBranchTrialResponse(boolean accept) {
        CHANNEL.sendToServer(new BranchTrialResponseMessage(accept));
    }

    public static void sendBossTelegraph(ServerPlayer player, String type, double x, double y, double z,
                                         float dirX, float dirZ, float radius, float length, float angleDegrees,
                                         int durationTicks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new BossTelegraphMessage(type, x, y, z,
                dirX, dirZ, radius, length, angleDegrees, durationTicks));
    }

    public static void sendEnter(String difficulty) {
        CHANNEL.sendToServer(new EnterDungeonMessage(difficulty));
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
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            lines.add(new LootLine(id.toString(), stack.getCount()));
        }
        if (!lines.isEmpty()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LootResultMessage(List.copyOf(lines)));
        }
    }

    public static void sendDeathSettlement(ServerPlayer player, int exp, int deaths, int penaltyPercent) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new DeathSettlementMessage(exp, deaths, penaltyPercent));
    }

    public static void sendDeathExit() {
        CHANNEL.sendToServer(new DeathExitMessage());
    }
}
