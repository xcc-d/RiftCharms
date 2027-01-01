package com.xcc.riftcharms.affix;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.PassiveDefinition;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * 从数据包 {@code data/<namespace>/passives/<id>.json} 加载被动定义（design D9.7）。
 */
public final class PassiveReloadListener extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String DIRECTORY = "passives";

    public PassiveReloadListener() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, PassiveDefinition> loaded = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            PassiveDefinition.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
                    .resultOrPartial(error -> RiftCharms.LOGGER.error(
                            "Failed to parse passive {}: {}", entry.getKey(), error))
                    .ifPresent(definition -> loaded.put(entry.getKey(), definition));
        }
        PassiveCatalog.replace(loaded);
        RiftCharms.LOGGER.info("Loaded {} passive(s)", loaded.size());
    }
}
