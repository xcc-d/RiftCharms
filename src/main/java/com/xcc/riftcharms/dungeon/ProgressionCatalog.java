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
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 副本等级与天赋树数据定义：
 * {@code progression/player_levels.json}、{@code talent_tree/<node>.json}。
 *
 * <p>天赋树节点为单文件节点：每个 JSON 的路径（如 {@code riftcharms:vitality_1}）就是节点 id；
 * 连线由节点自己的 {@code connections} 声明（可以写完整 id，也可写同命名空间的短 id），
 * 双向连接需两边都写；服务端按“相邻已点亮节点”校验是否可点亮。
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

    /**
     * 天赋树节点定义。
     *
     * @param kind 节点类型：{@code start}（起点，自动点亮）、{@code minor}、{@code notable}、{@code keystone}
     * @param requiredMastery 需要的专精总等级（所有熟练度轨道等级之和）
     * @param exclusiveGroup 互斥组（非空时同组只能点亮一个节点，例如旧版 5/10 级里程碑的二选一）
     */
    public record TalentNodeDef(ResourceLocation id, String nameKey, String descriptionKey,
                                double x, double y, String kind, int cost,
                                int requiredLevel, int requiredMastery, String exclusiveGroup,
                                List<ResourceLocation> connections, List<ThresholdEffect> effects) {

        public boolean isStart() {
            return "start".equals(kind);
        }
    }

    private static volatile LevelDef levels = new LevelDef(20, 1, List.of(100));
    private static volatile Map<ResourceLocation, TalentNodeDef> treeNodes = Map.of();

    public static LevelDef levels() {
        return levels;
    }

    public static Map<ResourceLocation, TalentNodeDef> treeNodes() {
        return treeNodes;
    }

    public static TalentNodeDef treeNode(ResourceLocation id) {
        return treeNodes.get(id);
    }

    public static void replaceLevels(LevelDef loaded) {
        levels = loaded;
    }

    public static void replaceTreeNodes(Map<ResourceLocation, TalentNodeDef> loaded) {
        treeNodes = Map.copyOf(loaded);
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

    public static final class TalentTreeListener extends DungeonCatalog.JsonReloadListener {
        public TalentTreeListener() {
            super("talent_tree");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, net.minecraft.server.packs.resources.ResourceManager resourceManager,
                             net.minecraft.util.profiling.ProfilerFiller profiler) {
            Map<ResourceLocation, TalentNodeDef> loaded = new HashMap<>();
            objects.forEach((id, element) -> {
                try {
                    JsonObject json = element.getAsJsonObject();
                    String kind = stringOr(json, "kind", "minor").toLowerCase(Locale.ROOT);
                    if (!kind.equals("start") && !kind.equals("minor") && !kind.equals("notable")
                            && !kind.equals("keystone")) {
                        throw new IllegalArgumentException("unknown kind: " + kind);
                    }
                    int cost = Math.max(0, intOr(json, "cost", kind.equals("start") ? 0 : 1));
                    if (kind.equals("start")) {
                        cost = 0;
                    }
                    List<ResourceLocation> connections = new ArrayList<>();
                    for (JsonElement connection : array(json, "connections")) {
                        if (connection.isJsonPrimitive()) {
                            ResourceLocation target = resolveId(id, connection.getAsString());
                            if (target != null) {
                                connections.add(target);
                            }
                        }
                    }
                    loaded.put(id, new TalentNodeDef(
                            id,
                            stringOr(json, "name_key", "talent.riftcharms.tree." + id.getPath()),
                            stringOr(json, "description_key", ""),
                            doubleOr(json, "x", 0.0),
                            doubleOr(json, "y", 0.0),
                            kind,
                            cost,
                            Math.max(1, intOr(json, "required_level", 1)),
                            Math.max(0, intOr(json, "required_mastery", 0)),
                            stringOr(json, "exclusive_group", ""),
                            List.copyOf(connections),
                            effects(json, "effects")));
                } catch (RuntimeException exception) {
                    RiftCharms.LOGGER.error("Failed to parse talent tree node {}: {}", id, exception.getMessage());
                }
            });
            replaceTreeNodes(loaded);
            RiftCharms.LOGGER.info("Loaded {} talent tree node(s)", loaded.size());
        }
    }

    /** 解析连线 id：含冒号按完整 id，否则沿用当前节点的命名空间。 */
    public static ResourceLocation resolveId(ResourceLocation context, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.indexOf(':') >= 0) {
            return ResourceLocation.tryParse(trimmed);
        }
        return ResourceLocation.tryParse(context.getNamespace() + ":" + trimmed);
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

    private static double doubleOr(JsonObject json, String key, double fallback) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsDouble() : fallback;
    }
}
