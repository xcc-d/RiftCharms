package com.xcc.riftcharms.dungeon;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** 裂隙钥匙：右键打开入场界面（选择难度与附近队友），进入副本时消耗。 */
public class DungeonKeyItem extends Item {

    public DungeonKeyItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            if (DungeonManager.isInDungeon(serverPlayer)) {
                serverPlayer.displayClientMessage(Component.translatable("message.riftcharms.dungeon.already_in"), true);
            } else {
                DungeonNetwork.openEntryScreen(serverPlayer);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.riftcharms.rift_key.desc").withStyle(ChatFormatting.GRAY));
    }
}
