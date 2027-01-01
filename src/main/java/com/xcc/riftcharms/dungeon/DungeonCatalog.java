package com.xcc.riftcharms.dungeon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xcc.riftcharms.RiftCharms;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.Vec3;

/**
 * 地牢数据定义（副本、房间模板、Boss）统一注册中心，数据来源为数据包 JSON：
 * {@code data/<namespace>/dungeons/<id>.json}、{@code dungeon_rooms/<id>.json}、{@code bosses/<id>.json}。
 *
 * <p>数据结构按 design D6 / roadmap P0-T08 规划，所有数值均可在数据包中调整。
 */
public final class DungeonCatalog {

    private DungeonCatalog() {
    }

    public record SpawnEntry(ResourceLocation entity, int count, double weight) {
    }

    public record LootEntry(ResourceLocation item, int min, int max, double weight,
                            double chance, boolean guaranteed) {
    }

    public record FloorDef(String type, List<ResourceLocation> rooms, List<SpawnEntry> mobs,
                           int expReward, boolean branch, List<ResourceLocation> branchRooms) {
    }

    public record DifficultyDef(double mobHealth, double mobDamage, double lootMultiplier, double expMultiplier) {
    }

    public record DungeonDef(ResourceLocation id, int recommendedLevel, List<FloorDef> floors,
                             Map<String, DifficultyDef> difficulties, ResourceLocation boss,
                             List<LootEntry> bossLoot, int completionExp, List<String> branchEvents) {
    }

    public record RoomTemplate(ResourceLocation id, int width, int depth, int height,
                               ResourceLocation floorBlock, ResourceLocation wallBlock,
                               ResourceLocation accentBlock, ResourceLocation lightBlock,
                               List<Vec3> spawnPoints, Vec3 entry, Vec3 exit, Vec3 branchPortal) {
    }

    public record BossSkill(String type, double radius, double length, double angleDegrees,
                            int telegraphTicks, int cooldownTicks, float damage) {
    }

    public record BossDef(ResourceLocation id, ResourceLocation entity, String nameKey,
                          double maxHealth, double attackDamage, double armor, double speed,
                          double scale, List<BossSkill> skills) {
    }

    private static volatile Map<ResourceLocation, DungeonDef> dungeons = Map.of();
    private static volatile Map<ResourceLocation, RoomTemplate> rooms = Map.of();
    private static volatile Map<ResourceLocation, BossDef> bosses = Map.of();

    public static Map<ResourceLocation, DungeonDef> dungeons() {
        return dungeons;
    }

    public static Map<ResourceLocation, RoomTemplate> rooms() {
        return rooms;
    }

    public static Map<ResourceLocation, BossDef> bosses() {
        return bosses;
    }

    public static DungeonDef dungeon(ResourceLocation id) {
        return dungeons.get(id);
    }

    public static RoomTemplate room(ResourceLocation id) {
        return rooms.get(id);
    }

    public static BossDef boss(ResourceLocation id) {
        return bosses.get(id);
    }

    public static void replaceDungeons(Map<ResourceLocation, DungeonDef> loaded) {
        dungeons = Map.copyOf(loaded);
    }

    public static void replaceRooms(Map<ResourceLocation, RoomTemplate> loaded) {
        rooms = Map.copyOf(loaded);
    }

    public static void replaceBosses(Map<ResourceLocation, BossDef> loaded) {
        bosses = Map.copyOf(loaded);
    }

    abstract static class JsonReloadListener extends SimplePreparableReloadListener<Map<ResourceLocation, JsonElement>> {
        private final String directory;

        JsonReloadListener(String directory) {
            this.directory = directory;
        }

        @Override
        protected Map<ResourceLocation, JsonElement> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
            Map<ResourceLocation, JsonElement> result = new HashMap<>();
            Map<ResourceLocation, Resource> resources = resourceManager.listResources(directory,
                    path -> path.getPath().endsWith(".json"));
            resources.forEach((resourceId, resource) -> {
                String path = resourceId.getPath();
                String relative = path.substring(directory.length() + 1, path.length() - ".json".length());
                ResourceLocation id = new ResourceLocation(resourceId.getNamespace(), relative);
                try (Reader reader = resource.openAsReader()) {
                    result.put(id, JsonParser.parseReader(reader));
                } catch (Exception exception) {
                    RiftCharms.LOGGER.error("Failed to read dungeon data {}: {}", resourceId, exception.getMessage());
                }
            });
            return result;
        }
    }

    public static final class DungeonsListener extends JsonReloadListener {
        public DungeonsListener() {
            super("dungeons");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                             ProfilerFiller profiler) {
            Map<ResourceLocation, DungeonDef> loaded = new HashMap<>();
            objects.forEach((id, json) -> {
                try {
                    loaded.put(id, parseDungeon(id, json.getAsJsonObject()));
                } catch (RuntimeException exception) {
                    RiftCharms.LOGGER.error("Failed to parse dungeon {}: {}", id, exception.getMessage());
                }
            });
            replaceDungeons(loaded);
            RiftCharms.LOGGER.info("Loaded {} dungeon(s)", loaded.size());
        }
    }

    public static final class RoomsListener extends JsonReloadListener {
        public RoomsListener() {
            super("dungeon_rooms");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                             ProfilerFiller profiler) {
            Map<ResourceLocation, RoomTemplate> loaded = new HashMap<>();
            objects.forEach((id, json) -> {
                try {
                    loaded.put(id, parseRoom(id, json.getAsJsonObject()));
                } catch (RuntimeException exception) {
                    RiftCharms.LOGGER.error("Failed to parse dungeon room {}: {}", id, exception.getMessage());
                }
            });
            replaceRooms(loaded);
            RiftCharms.LOGGER.info("Loaded {} dungeon room template(s)", loaded.size());
        }
    }

    public static final class BossesListener extends JsonReloadListener {
        public BossesListener() {
            super("bosses");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager,
                             ProfilerFiller profiler) {
            Map<ResourceLocation, BossDef> loaded = new HashMap<>();
            objects.forEach((id, json) -> {
                try {
                    loaded.put(id, parseBoss(id, json.getAsJsonObject()));
                } catch (RuntimeException exception) {
                    RiftCharms.LOGGER.error("Failed to parse boss {}: {}", id, exception.getMessage());
                }
            });
            replaceBosses(loaded);
            RiftCharms.LOGGER.info("Loaded {} boss definition(s)", loaded.size());
        }
    }

    private static DungeonDef parseDungeon(ResourceLocation id, JsonObject json) {
        int recommendedLevel = intOr(json, "recommended_level", 1);
        List<FloorDef> floors = new ArrayList<>();
        for (JsonElement element : array(json, "floors")) {
            JsonObject floor = element.getAsJsonObject();
            String type = stringOr(floor, "type", "combat");
            List<ResourceLocation> rooms = idList(floor, "rooms");
            List<SpawnEntry> mobs = new ArrayList<>();
            for (JsonElement mobElement : array(floor, "mobs")) {
                JsonObject mob = mobElement.getAsJsonObject();
                ResourceLocation entity = ResourceLocation.tryParse(stringOr(mob, "entity", "minecraft:zombie"));
                if (entity != null) {
                    mobs.add(new SpawnEntry(entity, intOr(mob, "count", 1), doubleOr(mob, "weight", 1.0)));
                }
            }
            boolean branch = boolOr(floor, "branch", false);
            floors.add(new FloorDef(type, rooms, mobs, intOr(floor, "exp", 0), branch,
                    idList(floor, "branch_rooms")));
        }
        Map<String, DifficultyDef> difficulties = new HashMap<>();
        JsonObject difficultyJson = json.has("difficulties") ? json.getAsJsonObject("difficulties") : new JsonObject();
        difficultyJson.entrySet().forEach(entry -> {
            JsonObject diff = entry.getValue().getAsJsonObject();
            difficulties.put(entry.getKey(), new DifficultyDef(
                    doubleOr(diff, "mob_health", 1.0),
                    doubleOr(diff, "mob_damage", 1.0),
                    doubleOr(diff, "loot_multiplier", 1.0),
                    doubleOr(diff, "exp_multiplier", 1.0)));
        });
        if (!difficulties.containsKey("normal")) {
            difficulties.put("normal", new DifficultyDef(1.0, 1.0, 1.0, 1.0));
        }
        ResourceLocation boss = ResourceLocation.tryParse(stringOr(json, "boss", "riftcharms:rift_guardian"));
        List<LootEntry> bossLoot = new ArrayList<>();
        for (JsonElement element : array(json, "boss_loot")) {
            JsonObject loot = element.getAsJsonObject();
            ResourceLocation item = ResourceLocation.tryParse(stringOr(loot, "item", "minecraft:air"));
            if (item != null) {
                bossLoot.add(new LootEntry(item, intOr(loot, "min", 1), intOr(loot, "max", 1),
                        doubleOr(loot, "weight", 1.0), doubleOr(loot, "chance", 1.0),
                        boolOr(loot, "guaranteed", false)));
            }
        }
        List<String> branchEvents = new ArrayList<>();
        for (JsonElement element : array(json, "branch_events")) {
            branchEvents.add(element.getAsString());
        }
        return new DungeonDef(id, recommendedLevel, List.copyOf(floors), Map.copyOf(difficulties), boss,
                List.copyOf(bossLoot), intOr(json, "completion_exp", 0), List.copyOf(branchEvents));
    }

    private static RoomTemplate parseRoom(ResourceLocation id, JsonObject json) {
        return new RoomTemplate(id,
                Math.max(8, intOr(json, "width", 21)),
                Math.max(8, intOr(json, "depth", 21)),
                Math.max(5, intOr(json, "height", 8)),
                blockId(json, "floor", "minecraft:stone_bricks"),
                blockId(json, "wall", "minecraft:deepslate_bricks"),
                blockId(json, "accent", "minecraft:polished_blackstone_bricks"),
                blockId(json, "light", "minecraft:shroomlight"),
                vecList(json, "spawn_points"),
                vec(json, "entry", new Vec3(10.5, 1.0, 19.5)),
                vec(json, "exit", new Vec3(10.5, 1.0, 1.5)),
                vec(json, "branch_portal", null));
    }

    private static BossDef parseBoss(ResourceLocation id, JsonObject json) {
        List<BossSkill> skills = new ArrayList<>();
        for (JsonElement element : array(json, "skills")) {
            JsonObject skill = element.getAsJsonObject();
            skills.add(new BossSkill(
                    stringOr(skill, "type", "circle"),
                    doubleOr(skill, "radius", 4.0),
                    doubleOr(skill, "length", 10.0),
                    doubleOr(skill, "angle", 60.0),
                    intOr(skill, "telegraph_ticks", 30),
                    intOr(skill, "cooldown_ticks", 80),
                    (float) doubleOr(skill, "damage", 6.0)));
        }
        return new BossDef(id,
                ResourceLocation.tryParse(stringOr(json, "entity", "minecraft:ravager")),
                stringOr(json, "name_key", "boss.riftcharms.rift_guardian"),
                doubleOr(json, "max_health", 200.0),
                doubleOr(json, "attack_damage", 8.0),
                doubleOr(json, "armor", 4.0),
                doubleOr(json, "speed", 0.28),
                doubleOr(json, "scale", 1.0),
                List.copyOf(skills));
    }

    private static List<ResourceLocation> idList(JsonObject json, String key) {
        List<ResourceLocation> result = new ArrayList<>();
        for (JsonElement element : array(json, key)) {
            ResourceLocation id = ResourceLocation.tryParse(element.getAsString());
            if (id != null) {
                result.add(id);
            }
        }
        return List.copyOf(result);
    }

    private static List<Vec3> vecList(JsonObject json, String key) {
        List<Vec3> result = new ArrayList<>();
        for (JsonElement element : array(json, key)) {
            JsonArray array = element.getAsJsonArray();
            if (array.size() >= 3) {
                result.add(new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()));
            }
        }
        return List.copyOf(result);
    }

    private static Vec3 vec(JsonObject json, String key, Vec3 fallback) {
        if (!json.has(key) || !json.get(key).isJsonArray()) {
            return fallback;
        }
        JsonArray array = json.getAsJsonArray(key);
        if (array.size() < 3) {
            return fallback;
        }
        return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }

    private static ResourceLocation blockId(JsonObject json, String key, String fallback) {
        ResourceLocation id = ResourceLocation.tryParse(stringOr(json, key, fallback));
        return id == null ? new ResourceLocation(fallback) : id;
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

    private static boolean boolOr(JsonObject json, String key, boolean fallback) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsBoolean() : fallback;
    }
}
