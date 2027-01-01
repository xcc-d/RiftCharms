package com.xcc.riftcharms.curio;

import java.util.Optional;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/**
 * 饰品物品基类：纯标签载体，不持有任何属性字段（design D3.1、conventions C4）。
 *
 * <p>饰品不提供基础属性，羁绊计数完全来自物品所属标签；
 * 实现 {@link ICurioItem} 以获得 Curios 佩戴能力，槽位与佩戴校验由 Curios 数据驱动。
 * 同一物品 ID 在裂隙饰品栏中最多只能装备一件。
 */
public class CharmItem extends Item implements ICurioItem {

    public CharmItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        if (!CharmSlots.RIFT_CHARM.equals(slotContext.identifier())) {
            return ICurioItem.super.canEquip(slotContext, stack);
        }
        LivingEntity wearer = slotContext.entity();
        if (wearer == null || stack.isEmpty()) {
            return ICurioItem.super.canEquip(slotContext, stack);
        }
        Optional<ICuriosItemHandler> inventory = CuriosApi.getCuriosInventory(wearer).resolve();
        if (inventory.isEmpty()) {
            return ICurioItem.super.canEquip(slotContext, stack);
        }
        Optional<ICurioStacksHandler> handler = inventory.get().getStacksHandler(CharmSlots.RIFT_CHARM);
        if (handler.isEmpty()) {
            return ICurioItem.super.canEquip(slotContext, stack);
        }
        IDynamicStackHandler stacks = handler.get().getStacks();
        int currentIndex = slotContext.index();
        for (int i = 0; i < stacks.getSlots(); i++) {
            if (i == currentIndex) {
                continue;
            }
            ItemStack equipped = stacks.getStackInSlot(i);
            if (!equipped.isEmpty() && equipped.getItem() == stack.getItem()) {
                return false;
            }
        }
        return ICurioItem.super.canEquip(slotContext, stack);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack) && ICurioItem.super.canEquipFromUse(slotContext, stack);
    }
}

