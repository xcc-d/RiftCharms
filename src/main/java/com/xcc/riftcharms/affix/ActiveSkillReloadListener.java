package com.xcc.riftcharms.affix;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ActiveSkillDefinition;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * 从数据包 {@code data/<namespace>/active_skills/<id>.json} 加载主动技能定义（design D9.8）。
 */
public final class ActiveSkillReloadListener extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String DIRECTORY = "active_skills";

    public ActiveSkillReloadListener() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, ActiveSkillDefinition> loaded = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            ActiveSkillDefinition.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
                    .resultOrPartial(error -> RiftCharms.LOGGER.error(
                            "Failed to parse active skill {}: {}", entry.getKey(), error))
                    .ifPresent(definition -> loaded.put(entry.getKey(), definition));
        }
        ActiveSkillCatalog.replace(loaded);
        RiftCharms.LOGGER.info("Loaded {} active skill(s)", loaded.size());
    }
}
