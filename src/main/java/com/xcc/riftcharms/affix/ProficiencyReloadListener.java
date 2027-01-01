package com.xcc.riftcharms.affix;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ProficiencyTable;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * 从数据包 {@code data/<namespace>/proficiency/<tag>.json} 加载熟练度表（design D9.6）。
 */
public final class ProficiencyReloadListener extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String DIRECTORY = "proficiency";

    public ProficiencyReloadListener() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, ProficiencyTable> loaded = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            ProficiencyTable.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
                    .resultOrPartial(error -> RiftCharms.LOGGER.error(
                            "Failed to parse proficiency table {}: {}", entry.getKey(), error))
                    .ifPresent(table -> loaded.put(entry.getKey(), table));
        }
        ProficiencyTables.replace(loaded);
        RiftCharms.LOGGER.info("Loaded {} proficiency table(s)", loaded.size());
    }
}
