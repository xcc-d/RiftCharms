package com.xcc.riftcharms.dungeon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ThresholdEffect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 副本等级与天赋数据定义：
 * {@code progression/player_levels.json}、{@code talents/<id>.json}、{@code talent_milestones/<level>.json}。
 */
public final class ProgressionCatalog {

    private ProgressionCatalog() {
    }

    public record LevelDef(int maxLevel, int talentPointsPerLevel, List<Integer> expToNext) {
        public int expForNext(int level) {
            if (level < 1) {
                return expToNext.isEmpty() ? 100 : expToNext.get(0);
            }
            int index = Math.min(level - 1, Math.max(0, expToNext.size() - 1));
            return expToNext.isEmpty() ? 100 : expToNext.get(index);
        }
    }

    public record TalentDef(ResourceLocation id, String nameKey, int maxRank, int costPerRank,
                            int requiredLevel, List<ThresholdEffect> effects) {
    }

    public record MilestoneOption(ResourceLocation id, String nameKey, List<ThresholdEffect> effects) {
    }

    public record MilestoneDef(int level, List<MilestoneOption> options) {
    }

    private static volatile LevelDef levels = new LevelDef(20, 1, List.of(100));
    private static volatile Map<ResourceLocation, TalentDef> talents = Map.of();
    private static volatile Map<Integer, MilestoneDef> milestones = Map.of();

    public static LevelDef levels() {
        return levels;
    }

    public static Map<ResourceLocation, TalentDef> talents() {
        return talents;
    }

    public static Map<Integer, MilestoneDef> milestones() {
        return milestones;
    }

    public static TalentDef talent(ResourceLocation id) {
        return talents.get(id);
    }

    public static MilestoneDef milestone(int level) {
        return milestones.get(level);
    }

    public static void replaceLevels(LevelDef loaded) {
        levels = loaded;
    }

    public static void replaceTalents(Map<ResourceLocation, TalentDef> loaded) {
        talents = Map.copyOf(loaded);
    }

    public static void replaceMilestones(Map<Integer, MilestoneDef> loaded) {
        milestones = Map.copyOf(loaded);
    }

    public static final class LevelsListener extends DungeonCatalog.JsonReloadListener {
        public LevelsListener() {
            super("progression");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, net.minecraft.server.packs.resources.ResourceManager resourceManager,
                             net.minecraft.util.profiling.ProfilerFiller profiler) {
            LevelDef loaded = new LevelDef(20, 1, List.of(100));
            JsonElement element = objects.get(new ResourceLocation(RiftCharms.MODID, "player_levels"));
            if (element == null && !objects.isEmpty()) {
                element = objects.values().iterator().next();
            }
            if (element != null && element.isJsonObject()) {
                JsonObject json = element.getAsJsonObject();
                int maxLevel = Math.max(1, intOr(json, "max_level", 20));
                int perLevel = Math.max(0, intOr(json, "talent_points_per_level", 1));
                List<Integer> curve = new ArrayList<>();
                for (JsonElement point : array(json, "exp_to_next")) {
                    curve.add(Math.max(1, point.getAsInt()));
                }
                if (curve.isEmpty()) {
                    curve.add(100);
                }
                loaded = new LevelDef(maxLevel, perLevel, List.copyOf(curve));
            }
            replaceLevels(loaded);
            RiftCharms.LOGGER.info("Loaded dungeon level progression (max level {})", loaded.maxLevel());
        }
    }

    public static final class TalentsListener extends DungeonCatalog.JsonReloadListener {
        public TalentsListener() {
            super("talents");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, net.minecraft.server.packs.resources.ResourceManager resourceManager,
                             net.minecraft.util.profiling.ProfilerFiller profiler) {
            Map<ResourceLocation, TalentDef> loaded = new HashMap<>();
            objects.forEach((id, element) -> {
                try {
                    JsonObject json = element.getAsJsonObject();
                    loaded.put(id, new TalentDef(id,
                            stringOr(json, "name_key", "talent.riftcharms." + id.getPath()),
                            Math.max(1, intOr(json, "max_rank", 1)),
                            Math.max(1, intOr(json, "cost_per_rank", 1)),
                            Math.max(1, intOr(json, "required_level", 1)),
                            effects(json, "effects")));
                } catch (RuntimeException exception) {
                    RiftCharms.LOGGER.error("Failed to parse talent {}: {}", id, exception.getMessage());
                }
            });
            replaceTalents(loaded);
            RiftCharms.LOGGER.info("Loaded {} talent(s)", loaded.size());
        }
    }

    public static final class MilestonesListener extends DungeonCatalog.JsonReloadListener {
        public MilestonesListener() {
            super("talent_milestones");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, net.minecraft.server.packs.resources.ResourceManager resourceManager,
                             net.minecraft.util.profiling.ProfilerFiller profiler) {
            Map<Integer, MilestoneDef> loaded = new HashMap<>();
            objects.forEach((id, element) -> {
                try {
                    JsonObject json = element.getAsJsonObject();
                    int level = intOr(json, "level", 1);
                    List<MilestoneOption> options = new ArrayList<>();
                    for (JsonElement optionElement : array(json, "options")) {
                        JsonObject option = optionElement.getAsJsonObject();
                        String optionId = stringOr(option, "id", "option_" + options.size());
                        options.add(new MilestoneOption(
                                new ResourceLocation(id.getNamespace(), id.getPath() + "/" + optionId),
                                stringOr(option, "name_key", "milestone.riftcharms." + optionId),
                                effects(option, "effects")));
                    }
                    loaded.put(level, new MilestoneDef(level, List.copyOf(options)));
                } catch (RuntimeException exception) {
                    RiftCharms.LOGGER.error("Failed to parse talent milestone {}: {}", id, exception.getMessage());
                }
            });
            replaceMilestones(loaded);
            RiftCharms.LOGGER.info("Loaded {} talent milestone(s)", loaded.size());
        }
    }

    private static List<ThresholdEffect> effects(JsonObject json, String key) {
        List<ThresholdEffect> result = new ArrayList<>();
        for (JsonElement element : array(json, key)) {
            ThresholdEffect.CODEC.parse(JsonOps.INSTANCE, element)
                    .resultOrPartial(error -> RiftCharms.LOGGER.error("Invalid talent effect: {}", error))
                    .ifPresent(result::add);
        }
        return List.copyOf(result);
    }

    private static JsonArray array(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonArray() ? json.getAsJsonArray(key) : new JsonArray();
    }

    private static String stringOr(JsonObject json, String key, String fallback) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : fallback;
    }

    private static int intOr(JsonObject json, String key, int fallback) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsInt() : fallback;
    }
}
