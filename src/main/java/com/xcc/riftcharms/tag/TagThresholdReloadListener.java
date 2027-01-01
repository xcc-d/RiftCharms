package com.xcc.riftcharms.tag;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.TagThresholdTable;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * 从数据包 {@code data/<namespace>/tag_thresholds/<tag>.json} 加载阈值效果表（design D9.3）。
 */
public final class TagThresholdReloadListener extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String DIRECTORY = "tag_thresholds";

    public TagThresholdReloadListener() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, TagThresholdTable> loaded = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            TagThresholdTable.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
                    .resultOrPartial(error -> RiftCharms.LOGGER.error(
                            "Failed to parse tag threshold table {}: {}", entry.getKey(), error))
                    .ifPresent(table -> loaded.put(entry.getKey(), table));
        }
        TagThresholds.replace(loaded);
        RiftCharms.LOGGER.info("Loaded {} tag threshold table(s)", loaded.size());
    }
}
