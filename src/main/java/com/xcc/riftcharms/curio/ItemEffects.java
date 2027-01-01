package com.xcc.riftcharms.curio;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ItemEffectTable;
import com.xcc.riftcharms.data.ThresholdEffect;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/**
 * 饰品专属效果注册中心：保存数据包重载后的表，并按玩家当前佩戴的饰品计算生效效果（design D9.5，roadmap P0-T13）。
 *
 * <p>同一物品 ID 在多个栏位只生效一次；效果只由佩戴状态派生，不持久化。
 * 物品类本身不持有任何效果字段，所有效果与数值均来自数据文件。
 */
public final class ItemEffects {

    private static volatile Map<ResourceLocation, ItemEffectTable> tables = Map.of();

    private ItemEffects() {
    }

    /** 某个饰品某条生效效果。 */
    public record ActiveEffect(ResourceLocation itemId, int index, ThresholdEffect effect) {

        /** 稳定的效果来源键，用于标识属性修饰符 UUID 与条件状态；与标签阈值来源键空间隔离。 */
        public String sourceKey() {
            return "item:" + itemId + "#" + index;
        }
    }

    /** 数据包重载完成后整体替换表集合。 */
    public static void replace(Map<ResourceLocation, ItemEffectTable> loaded) {
        tables = Map.copyOf(loaded);
    }

    public static Map<ResourceLocation, ItemEffectTable> tables() {
        return tables;
    }

    /** 返回玩家当前佩戴饰品的全部专属效果（同 ID 去重，按物品 ID 与配置顺序稳定输出）。 */
    public static List<ActiveEffect> activeEffects(ServerPlayer player) {
        Map<ResourceLocation, ItemEffectTable> snapshot = tables;
        if (snapshot.isEmpty()) {
            return List.of();
        }
        Set<Item> equipped = equippedUniqueItems(player);
        if (equipped.isEmpty()) {
            return List.of();
        }
        List<ActiveEffect> active = new ArrayList<>();
        snapshot.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(tableEntry -> {
                    ResourceLocation itemId = tableEntry.getKey();
                    Item item = BuiltInRegistries.ITEM.get(itemId);
                    if (item == null || !equipped.contains(item)) {
                        return;
                    }
                    List<ThresholdEffect> effects = tableEntry.getValue().effects();
                    for (int i = 0; i < effects.size(); i++) {
                        active.add(new ActiveEffect(itemId, i, effects.get(i)));
                    }
                });
        return active;
    }

    private static Set<Item> equippedUniqueItems(ServerPlayer player) {
        Optional<ICuriosItemHandler> inventory = CuriosApi.getCuriosInventory(player).resolve();
        if (inventory.isEmpty()) {
            return Set.of();
        }
        Optional<ICurioStacksHandler> handler = inventory.get().getStacksHandler(CharmSlots.RIFT_CHARM);
        if (handler.isEmpty()) {
            return Set.of();
        }
        IDynamicStackHandler stacks = handler.get().getStacks();
        Set<Item> seen = new HashSet<>();
        for (int i = 0; i < stacks.getSlots(); i++) {
            ItemStack stack = stacks.getStackInSlot(i);
            if (!stack.isEmpty()) {
                seen.add(stack.getItem());
            }
        }
        return seen;
    }
}
