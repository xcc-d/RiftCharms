package com.xcc.riftcharms.client;

import com.xcc.riftcharms.curio.ItemEffectSync;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端缓存的饰品专属效果描述，由服务端 item_effects 表同步而来（design D9.5）。
 */
public final class ItemEffectClientState {

    private static volatile Map<ResourceLocation, List<Component>> effects = Map.of();

    private ItemEffectClientState() {
    }

    public static void accept(List<ItemEffectSync.ItemEntry> entries) {
        Map<ResourceLocation, List<Component>> next = new HashMap<>();
        for (ItemEffectSync.ItemEntry entry : entries) {
            ResourceLocation itemId = ResourceLocation.tryParse(entry.itemId());
            if (itemId == null) {
                continue;
            }
            List<Component> lines = new ArrayList<>(entry.effectJson().size());
            for (String json : entry.effectJson()) {
                Component component = Component.Serializer.fromJson(json);
                if (component != null) {
                    lines.add(component);
                }
            }
            next.put(itemId, List.copyOf(lines));
        }
        effects = Map.copyOf(next);
    }

    public static List<Component> effects(ResourceLocation itemId) {
        return effects.getOrDefault(itemId, List.of());
    }
}
