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
 * 玩家跨局进度（熟练度点数、已装备被动/主动、技能预设）的显式持久化（design D2 / D4 / D5，conventions C4）。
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

    private final Map<UUID, Map<ResourceLocation, Double>> proficiency = new HashMap<>();
    private final Map<UUID, List<ResourceLocation>> equippedPassives = new HashMap<>();
    private final Map<UUID, List<ResourceLocation>> equippedActives = new HashMap<>();
    private final Map<UUID, Map<Integer, SkillLoadout>> presets = new HashMap<>();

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
                double points = profTag.getDouble(key);
                if (points <= 0.0) {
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
            for (int j = 0; j < presetList.size(); j++) {
                CompoundTag presetTag = presetList.getCompound(j);
                int slot = presetTag.getInt("slot");
                SkillLoadout loadout = new SkillLoadout(
                        readLocations(presetTag.getList("passives", Tag.TAG_STRING)),
                        readLocations(presetTag.getList("actives", Tag.TAG_STRING)));
                data.presets.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(slot, loadout);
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
            Map<ResourceLocation, Double> points = proficiency.get(playerId);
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
            Map<Integer, SkillLoadout> playerPresets = presets.get(playerId);
            if (playerPresets != null && !playerPresets.isEmpty()) {
                ListTag presetList = new ListTag();
                for (Map.Entry<Integer, SkillLoadout> entry : playerPresets.entrySet()) {
                    CompoundTag presetTag = new CompoundTag();
                    presetTag.putInt("slot", entry.getKey());
                    presetTag.put("passives", saveLocations(entry.getValue().passives()));
                    presetTag.put("actives", saveLocations(entry.getValue().actives()));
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

    public double getProficiencyPoints(UUID playerId, ResourceLocation trackId) {
        Map<ResourceLocation, Double> points = proficiency.get(playerId);
        return points == null ? 0.0 : points.getOrDefault(trackId, 0.0);
    }

    public Map<ResourceLocation, Double> getProficiencyPoints(UUID playerId) {
        Map<ResourceLocation, Double> points = proficiency.get(playerId);
        return points == null ? Map.of() : Map.copyOf(points);
    }

    public void setProficiencyPoints(UUID playerId, ResourceLocation trackId, double points) {
        if (points <= 0.0) {
            Map<ResourceLocation, Double> existing = proficiency.get(playerId);
            if (existing != null) {
                existing.remove(trackId);
                if (existing.isEmpty()) {
                    proficiency.remove(playerId);
                }
            }
        } else {
            proficiency.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(trackId, points);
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

    public SkillLoadout getPreset(UUID playerId, int slot) {
        Map<Integer, SkillLoadout> playerPresets = presets.get(playerId);
        return playerPresets == null ? null : playerPresets.get(slot);
    }

    public void savePreset(UUID playerId, int slot, SkillLoadout loadout) {
        presets.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(slot, loadout);
        setDirty();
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

    private static CompoundTag saveProficiency(Map<ResourceLocation, Double> points) {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<ResourceLocation, Double> entry : points.entrySet()) {
            if (entry.getValue() > 0.0) {
                tag.putDouble(entry.getKey().toString(), entry.getValue());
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
