package com.xcc.riftcharms.affix;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 玩家跨局进度（熟练度点数、已装备被动）的显式持久化（design D2 / D4，conventions C4）。
 *
 * <p>使用世界级 {@link SavedData} 按玩家 UUID 存储；不依赖内存缓存，退出重进/死亡后保留。
 */
public final class PlayerProgressData extends SavedData {

    private static final String DATA_NAME = "riftcharms_progress";

    private final Map<UUID, Map<ResourceLocation, Double>> proficiency = new HashMap<>();
    private final Map<UUID, List<ResourceLocation>> equippedPassives = new HashMap<>();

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
                ResourceLocation schoolId = ResourceLocation.tryParse(key);
                if (schoolId != null) {
                    data.proficiency.computeIfAbsent(playerId, ignored -> new HashMap<>())
                            .put(schoolId, points);
                }
            }
            ListTag passiveList = playerTag.getList("passives", Tag.TAG_STRING);
            for (int j = 0; j < passiveList.size(); j++) {
                ResourceLocation passiveId = ResourceLocation.tryParse(passiveList.getString(j));
                if (passiveId != null) {
                    data.equippedPassives.computeIfAbsent(playerId, ignored -> new ArrayList<>())
                            .add(passiveId);
                }
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag players = new ListTag();
        for (UUID playerId : proficiency.keySet()) {
            Map<ResourceLocation, Double> points = proficiency.get(playerId);
            if (points == null || points.isEmpty()) {
                continue;
            }
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString("uuid", playerId.toString());
            playerTag.put("proficiency", saveProficiency(points));
            List<ResourceLocation> passives = equippedPassives.get(playerId);
            if (passives != null) {
                playerTag.put("passives", savePassives(passives));
            }
            players.add(playerTag);
        }
        for (UUID playerId : equippedPassives.keySet()) {
            if (proficiency.containsKey(playerId)) {
                continue;
            }
            List<ResourceLocation> passives = equippedPassives.get(playerId);
            if (passives == null || passives.isEmpty()) {
                continue;
            }
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString("uuid", playerId.toString());
            playerTag.put("passives", savePassives(passives));
            players.add(playerTag);
        }
        tag.put("players", players);
        return tag;
    }

    public double getProficiencyPoints(UUID playerId, ResourceLocation schoolId) {
        Map<ResourceLocation, Double> points = proficiency.get(playerId);
        return points == null ? 0.0 : points.getOrDefault(schoolId, 0.0);
    }

    public Map<ResourceLocation, Double> getProficiencyPoints(UUID playerId) {
        Map<ResourceLocation, Double> points = proficiency.get(playerId);
        return points == null ? Map.of() : Map.copyOf(points);
    }

    public void setProficiencyPoints(UUID playerId, ResourceLocation schoolId, double points) {
        if (points <= 0.0) {
            Map<ResourceLocation, Double> existing = proficiency.get(playerId);
            if (existing != null) {
                existing.remove(schoolId);
                if (existing.isEmpty()) {
                    proficiency.remove(playerId);
                }
            }
        } else {
            proficiency.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(schoolId, points);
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

    private static CompoundTag saveProficiency(Map<ResourceLocation, Double> points) {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<ResourceLocation, Double> entry : points.entrySet()) {
            if (entry.getValue() > 0.0) {
                tag.putDouble(entry.getKey().toString(), entry.getValue());
            }
        }
        return tag;
    }

    private static ListTag savePassives(List<ResourceLocation> passives) {
        ListTag list = new ListTag();
        for (ResourceLocation passiveId : passives) {
            list.add(StringTag.valueOf(passiveId.toString()));
        }
        return list;
    }
}
