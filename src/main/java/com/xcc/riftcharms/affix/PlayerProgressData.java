package com.xcc.riftcharms.affix;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 玩家跨局进度（熟练度整数点数、已装备被动/主动、命名技能预设）的显式持久化
 * （design D2 / D4 / D5，conventions C4）。
 *
 * <p>使用世界级 {@link SavedData} 按玩家 UUID 存储；不依赖内存缓存，退出重进/死亡后保留。
 */
public final class PlayerProgressData extends SavedData {

    private static final String DATA_NAME = "riftcharms_progress";

    public record SkillLoadout(List<ResourceLocation> passives, List<ResourceLocation> actives) {

        public SkillLoadout {
            passives = List.copyOf(passives);
            actives = List.copyOf(actives);
        }
    }

    public record SkillPreset(int id, String name, SkillLoadout loadout) {
    }

    private final Map<UUID, Map<ResourceLocation, Integer>> proficiency = new HashMap<>();
    private final Map<UUID, List<ResourceLocation>> equippedPassives = new HashMap<>();
    private final Map<UUID, List<ResourceLocation>> equippedActives = new HashMap<>();
    private final Map<UUID, List<SkillPreset>> presets = new HashMap<>();

    public static PlayerProgressData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(PlayerProgressData::load, PlayerProgressData::new, DATA_NAME);
    }

    public static PlayerProgressData load(CompoundTag tag) {
        PlayerProgressData data = new PlayerProgressData();
        ListTag players = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag playerTag = players.getCompound(i);
            UUID playerId;
            try {
                playerId = UUID.fromString(playerTag.getString("uuid"));
            } catch (IllegalArgumentException exception) {
                continue;
            }
            CompoundTag profTag = playerTag.getCompound("proficiency");
            for (String key : profTag.getAllKeys()) {
                int points;
                if (profTag.contains(key, Tag.TAG_INT)) {
                    points = profTag.getInt(key);
                } else if (profTag.contains(key, Tag.TAG_DOUBLE)) {
                    points = (int) Math.round(profTag.getDouble(key));
                } else if (profTag.contains(key, Tag.TAG_FLOAT)) {
                    points = Math.round(profTag.getFloat(key));
                } else {
                    continue;
                }
                if (points <= 0) {
                    continue;
                }
                ResourceLocation trackId = ResourceLocation.tryParse(key);
                if (trackId != null) {
                    data.proficiency.computeIfAbsent(playerId, ignored -> new HashMap<>())
                            .put(trackId, points);
                }
            }
            data.equippedPassives.put(playerId, readLocations(playerTag.getList("passives", Tag.TAG_STRING)));
            data.equippedActives.put(playerId, readLocations(playerTag.getList("actives", Tag.TAG_STRING)));

            ListTag presetList = playerTag.getList("presets", Tag.TAG_COMPOUND);
            if (!presetList.isEmpty()) {
                List<SkillPreset> loadedPresets = new ArrayList<>();
                Set<Integer> usedIds = new HashSet<>();
                for (int j = 0; j < presetList.size(); j++) {
                    CompoundTag presetTag = presetList.getCompound(j);
                    int id = -1;
                    String name = null;
                    if (presetTag.contains("id", Tag.TAG_INT)) {
                        id = presetTag.getInt("id");
                    } else if (presetTag.contains("slot", Tag.TAG_INT)) {
                        id = presetTag.getInt("slot");
                        name = "预设 " + (id + 1);
                    }
                    if (presetTag.contains("name", Tag.TAG_STRING)) {
                        name = presetTag.getString("name");
                    }
                    while (id < 0 || usedIds.contains(id)) {
                        id = maxPresetId(loadedPresets) + 1;
                        if (usedIds.contains(id)) {
                            break;
                        }
                    }
                    if (id < 0 || usedIds.contains(id)) {
                        continue;
                    }
                    usedIds.add(id);
                    if (name == null || name.isBlank()) {
                        name = "预设 " + (loadedPresets.size() + 1);
                    }
                    SkillLoadout loadout = new SkillLoadout(
                            readLocations(presetTag.getList("passives", Tag.TAG_STRING)),
                            readLocations(presetTag.getList("actives", Tag.TAG_STRING)));
                    int sameNameIndex = -1;
                    for (int k = 0; k < loadedPresets.size(); k++) {
                        if (loadedPresets.get(k).name().equals(name)) {
                            sameNameIndex = k;
                            break;
                        }
                    }
                    if (sameNameIndex >= 0) {
                        // 旧存档若已有同名预设，按覆盖规则合并：保留先出现项的位置与 ID，采用较新的配装
                        SkillPreset kept = loadedPresets.get(sameNameIndex);
                        loadedPresets.set(sameNameIndex, new SkillPreset(kept.id(), name, loadout));
                    } else {
                        loadedPresets.add(new SkillPreset(id, name, loadout));
                    }
                }
                if (!loadedPresets.isEmpty()) {
                    data.presets.put(playerId, loadedPresets);
                }
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        Set<UUID> playerIds = new HashSet<>();
        playerIds.addAll(proficiency.keySet());
        playerIds.addAll(equippedPassives.keySet());
        playerIds.addAll(equippedActives.keySet());
        playerIds.addAll(presets.keySet());

        ListTag players = new ListTag();
        for (UUID playerId : playerIds) {
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString("uuid", playerId.toString());
            Map<ResourceLocation, Integer> points = proficiency.get(playerId);
            if (points != null && !points.isEmpty()) {
                playerTag.put("proficiency", saveProficiency(points));
            }
            List<ResourceLocation> passives = equippedPassives.get(playerId);
            if (passives != null && !passives.isEmpty()) {
                playerTag.put("passives", saveLocations(passives));
            }
            List<ResourceLocation> actives = equippedActives.get(playerId);
            if (actives != null && !actives.isEmpty()) {
                playerTag.put("actives", saveLocations(actives));
            }
            List<SkillPreset> playerPresets = presets.get(playerId);
            if (playerPresets != null && !playerPresets.isEmpty()) {
                ListTag presetList = new ListTag();
                for (SkillPreset preset : playerPresets) {
                    CompoundTag presetTag = new CompoundTag();
                    presetTag.putInt("id", preset.id());
                    presetTag.putString("name", preset.name());
                    presetTag.put("passives", saveLocations(preset.loadout().passives()));
                    presetTag.put("actives", saveLocations(preset.loadout().actives()));
                    presetList.add(presetTag);
                }
                playerTag.put("presets", presetList);
            }
            if (!playerTag.isEmpty()) {
                players.add(playerTag);
            }
        }
        tag.put("players", players);
        return tag;
    }

    public int getProficiencyPoints(UUID playerId, ResourceLocation trackId) {
        Map<ResourceLocation, Integer> points = proficiency.get(playerId);
        return points == null ? 0 : points.getOrDefault(trackId, 0);
    }

    public Map<ResourceLocation, Integer> getProficiencyPoints(UUID playerId) {
        Map<ResourceLocation, Integer> points = proficiency.get(playerId);
        return points == null ? Map.of() : Map.copyOf(points);
    }

    public void setProficiencyPoints(UUID playerId, ResourceLocation trackId, int points) {
        int clamped = Math.max(0, points);
        if (clamped == 0) {
            Map<ResourceLocation, Integer> existing = proficiency.get(playerId);
            if (existing != null) {
                existing.remove(trackId);
                if (existing.isEmpty()) {
                    proficiency.remove(playerId);
                }
            }
        } else {
            proficiency.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(trackId, clamped);
        }
        setDirty();
    }

    public List<ResourceLocation> getEquippedPassives(UUID playerId) {
        List<ResourceLocation> passives = equippedPassives.get(playerId);
        return passives == null ? List.of() : List.copyOf(passives);
    }

    public void equipPassive(UUID playerId, ResourceLocation passiveId) {
        List<ResourceLocation> passives = equippedPassives.computeIfAbsent(playerId, ignored -> new ArrayList<>());
        if (!passives.contains(passiveId)) {
            passives.add(passiveId);
            setDirty();
        }
    }

    public void unequipPassive(UUID playerId, ResourceLocation passiveId) {
        List<ResourceLocation> passives = equippedPassives.get(playerId);
        if (passives != null && passives.remove(passiveId)) {
            if (passives.isEmpty()) {
                equippedPassives.remove(playerId);
            }
            setDirty();
        }
    }

    public void setEquippedPassives(UUID playerId, List<ResourceLocation> passiveIds) {
        if (passiveIds.isEmpty()) {
            equippedPassives.remove(playerId);
        } else {
            equippedPassives.put(playerId, new ArrayList<>(passiveIds));
        }
        setDirty();
    }

    public List<ResourceLocation> getEquippedActives(UUID playerId) {
        List<ResourceLocation> actives = equippedActives.get(playerId);
        return actives == null ? List.of() : List.copyOf(actives);
    }

    public void equipActive(UUID playerId, ResourceLocation activeId) {
        List<ResourceLocation> actives = equippedActives.computeIfAbsent(playerId, ignored -> new ArrayList<>());
        if (!actives.contains(activeId)) {
            actives.add(activeId);
            setDirty();
        }
    }

    public void unequipActive(UUID playerId, ResourceLocation activeId) {
        List<ResourceLocation> actives = equippedActives.get(playerId);
        if (actives != null && actives.remove(activeId)) {
            if (actives.isEmpty()) {
                equippedActives.remove(playerId);
            }
            setDirty();
        }
    }

    public void setEquippedActives(UUID playerId, List<ResourceLocation> activeIds) {
        if (activeIds.isEmpty()) {
            equippedActives.remove(playerId);
        } else {
            equippedActives.put(playerId, new ArrayList<>(activeIds));
        }
        setDirty();
    }

    public List<SkillPreset> getPresets(UUID playerId) {
        List<SkillPreset> playerPresets = presets.get(playerId);
        return playerPresets == null ? List.of() : List.copyOf(playerPresets);
    }

    public SkillPreset getPreset(UUID playerId, int presetId) {
        List<SkillPreset> playerPresets = presets.get(playerId);
        if (playerPresets == null) {
            return null;
        }
        for (SkillPreset preset : playerPresets) {
            if (preset.id() == presetId) {
                return preset;
            }
        }
        return null;
    }

    /**
     * 保存技能预设：同名预设互相覆盖（保留原 ID 与排序位置，仅更新配装并合并历史重复项）；
     * 不存在同名时新建。
     */
    public int savePreset(UUID playerId, String name, SkillLoadout loadout) {
        List<SkillPreset> playerPresets = presets.computeIfAbsent(playerId, ignored -> new ArrayList<>());
        int sameNameIndex = -1;
        for (int i = 0; i < playerPresets.size(); i++) {
            if (playerPresets.get(i).name().equals(name)) {
                sameNameIndex = i;
                break;
            }
        }
        if (sameNameIndex >= 0) {
            SkillPreset kept = playerPresets.get(sameNameIndex);
            for (int i = playerPresets.size() - 1; i > sameNameIndex; i--) {
                if (playerPresets.get(i).name().equals(name)) {
                    playerPresets.remove(i);
                }
            }
            playerPresets.set(sameNameIndex, new SkillPreset(kept.id(), name, loadout));
            setDirty();
            return kept.id();
        }
        int nextId = maxPresetId(playerPresets) + 1;
        SkillPreset preset = new SkillPreset(nextId, name, loadout);
        playerPresets.add(preset);
        setDirty();
        return nextId;
    }

    public boolean deletePreset(UUID playerId, int presetId) {
        List<SkillPreset> playerPresets = presets.get(playerId);
        if (playerPresets == null) {
            return false;
        }
        boolean removed = playerPresets.removeIf(preset -> preset.id() == presetId);
        if (removed) {
            if (playerPresets.isEmpty()) {
                presets.remove(playerId);
            }
            setDirty();
        }
        return removed;
    }

    private static int maxPresetId(List<SkillPreset> list) {
        int max = 0;
        for (SkillPreset preset : list) {
            max = Math.max(max, preset.id());
        }
        return max;
    }

    private static List<ResourceLocation> readLocations(ListTag list) {
        List<ResourceLocation> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
            if (id != null && !result.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    private static CompoundTag saveProficiency(Map<ResourceLocation, Integer> points) {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<ResourceLocation, Integer> entry : points.entrySet()) {
            if (entry.getValue() > 0) {
                tag.putInt(entry.getKey().toString(), entry.getValue());
            }
        }
        return tag;
    }

    private static ListTag saveLocations(List<ResourceLocation> ids) {
        ListTag list = new ListTag();
        for (ResourceLocation id : ids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        return list;
    }
}
