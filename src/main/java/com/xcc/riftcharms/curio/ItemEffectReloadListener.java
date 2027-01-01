package com.xcc.riftcharms.curio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ItemEffectTable;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * 从数据包 {@code data/<namespace>/item_effects/<item_id>.json} 加载饰品专属效果表（design D9.5）。
 *
 * <p>文件路径中的 {@code <namespace>:<item_id>} 即目标物品 ID；单个文件解析失败只跳过该文件。
 */
public final class ItemEffectReloadListener extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String DIRECTORY = "item_effects";

    public ItemEffectReloadListener() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, ItemEffectTable> loaded = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            ResourceLocation itemId = entry.getKey();
            if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
                RiftCharms.LOGGER.warn("Skipping item effect table for unknown item {}", itemId);
                continue;
            }
            ItemEffectTable.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
                    .resultOrPartial(error -> RiftCharms.LOGGER.error(
                            "Failed to parse item effect table {}: {}", itemId, error))
                    .ifPresent(table -> loaded.put(itemId, table));
        }
        ItemEffects.replace(loaded);
        ItemEffectSync.markDirty();
        RiftCharms.LOGGER.info("Loaded {} item effect table(s)", loaded.size());
    }
}
