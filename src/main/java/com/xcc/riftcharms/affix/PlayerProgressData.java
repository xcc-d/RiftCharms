package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.dungeon.ProgressionCatalog;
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

    /**
     * 调试用玩家状态快照（每名玩家仅保留一份，再次保存覆盖旧快照）。
     * 记录进度数据中的全部字段以及裂隙饰品栏位数量；快照本身不随状态回溯或清空而改变。
     */
    public record PlayerSnapshot(Map<ResourceLocation, Integer> proficiency,
                                 List<ResourceLocation> passives,
                                 List<ResourceLocation> actives,
                                 List<SkillPreset> presets,
                                 Map<ResourceLocation, Integer> bondBonuses,
                                 int passiveSlotBonus,
                                 int activeSlotBonus,
                                 int charmSlots,
                                 int riftLevel,
                                 int riftExp,
                                 int talentPoints,
                                 Map<ResourceLocation, Integer> allocatedTalents,
                                 Map<Integer, ResourceLocation> milestoneChoices) {

        public PlayerSnapshot {
            proficiency = Map.copyOf(proficiency);
            passives = List.copyOf(passives);
            actives = List.copyOf(actives);
            presets = List.copyOf(presets);
            bondBonuses = Map.copyOf(bondBonuses);
            allocatedTalents = Map.copyOf(allocatedTalents);
            milestoneChoices = Map.copyOf(milestoneChoices);
        }
    }

    private final Map<UUID, Map<ResourceLocation, Integer>> proficiency = new HashMap<>();
    private final Map<UUID, List<ResourceLocation>> equippedPassives = new HashMap<>();
    private final Map<UUID, List<ResourceLocation>> equippedActives = new HashMap<>();
    private final Map<UUID, List<SkillPreset>> presets = new HashMap<>();
    /** 共鸣加值（按标签存储的有符号修正，最终计数仍夹在 0..该标签最高阈值档）。 */
    private final Map<UUID, Map<ResourceLocation, Integer>> bondBonuses = new HashMap<>();
    /** 被动栏位上限加值（相对初始栏位的偏移，命令调试与后续局外成长共用）。 */
    private final Map<UUID, Integer> passiveSlotBonuses = new HashMap<>();
    /** 主动按键位上限加值（相对初始栏位的偏移）。 */
    private final Map<UUID, Integer> activeSlotBonuses = new HashMap<>();
    /** 调试快照：每名玩家最多一份。 */
    private final Map<UUID, PlayerSnapshot> snapshots = new HashMap<>();
    /** 副本等级与经验（初始 1 级 / 0 经验）。 */
    private final Map<UUID, Integer> riftLevels = new HashMap<>();
    private final Map<UUID, Integer> riftExp = new HashMap<>();
    /** 未使用天赋点。 */
    private final Map<UUID, Integer> talentPoints = new HashMap<>();
    /** 已分配基础天赋：天赋 id -> 等级。 */
    private final Map<UUID, Map<ResourceLocation, Integer>> allocatedTalents = new HashMap<>();
    /** 已达到的等级里程碑选择：里程碑等级 -> 选项 id。 */
    private final Map<UUID, Map<Integer, ResourceLocation>> milestoneChoices = new HashMap<>();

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
            Map<ResourceLocation, Integer> loadedPoints = readProficiency(playerTag.getCompound("proficiency"));
            if (!loadedPoints.isEmpty()) {
                data.proficiency.put(playerId, new HashMap<>(loadedPoints));
            }
            data.equippedPassives.put(playerId, readLocations(playerTag.getList("passives", Tag.TAG_STRING)));
            data.equippedActives.put(playerId, readLocations(playerTag.getList("actives", Tag.TAG_STRING)));

            Map<ResourceLocation, Integer> loadedBondBonuses = readBondBonuses(playerTag.getCompound("bond_bonus"));
            if (!loadedBondBonuses.isEmpty()) {
                data.bondBonuses.put(playerId, new HashMap<>(loadedBondBonuses));
            }
            if (playerTag.contains("passive_slot_bonus", Tag.TAG_INT)) {
                int bonus = playerTag.getInt("passive_slot_bonus");
                if (bonus != 0) {
                    data.passiveSlotBonuses.put(playerId, bonus);
                }
            }
            if (playerTag.contains("active_slot_bonus", Tag.TAG_INT)) {
                int bonus = playerTag.getInt("active_slot_bonus");
                if (bonus != 0) {
                    data.activeSlotBonuses.put(playerId, bonus);
                }
            }

            List<SkillPreset> loadedPresets = readPresets(playerTag.getList("presets", Tag.TAG_COMPOUND));
            if (!loadedPresets.isEmpty()) {
                data.presets.put(playerId, loadedPresets);
            }
            if (playerTag.contains("snapshot", Tag.TAG_COMPOUND)) {
                data.snapshots.put(playerId, readSnapshot(playerTag.getCompound("snapshot")));
            }
            if (playerTag.contains("rift_level", Tag.TAG_INT)) {
                int level = Math.max(1, playerTag.getInt("rift_level"));
                if (level != 1) {
                    data.riftLevels.put(playerId, level);
                }
            }
            if (playerTag.contains("rift_exp", Tag.TAG_INT)) {
                int exp = Math.max(0, playerTag.getInt("rift_exp"));
                if (exp != 0) {
                    data.riftExp.put(playerId, exp);
                }
            }
            if (playerTag.contains("talent_points", Tag.TAG_INT)) {
                int points = Math.max(0, playerTag.getInt("talent_points"));
                if (points != 0) {
                    data.talentPoints.put(playerId, points);
                }
            }
            Map<ResourceLocation, Integer> loadedTalents = readProficiency(playerTag.getCompound("talents"));
            if (!loadedTalents.isEmpty()) {
                data.allocatedTalents.put(playerId, new HashMap<>(loadedTalents));
            }
            Map<Integer, ResourceLocation> loadedMilestones = new HashMap<>();
            CompoundTag milestoneTag = playerTag.getCompound("milestones");
            for (String key : milestoneTag.getAllKeys()) {
                try {
                    ResourceLocation option = ResourceLocation.tryParse(milestoneTag.getString(key));
                    if (option != null) {
                        loadedMilestones.put(Integer.parseInt(key), option);
                    }
                } catch (NumberFormatException ignored) {
                    // 跳过损坏的里程碑记录
                }
            }
            if (!loadedMilestones.isEmpty()) {
                data.milestoneChoices.put(playerId, loadedMilestones);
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
        playerIds.addAll(bondBonuses.keySet());
        playerIds.addAll(passiveSlotBonuses.keySet());
        playerIds.addAll(activeSlotBonuses.keySet());
        playerIds.addAll(snapshots.keySet());
        playerIds.addAll(riftLevels.keySet());
        playerIds.addAll(riftExp.keySet());
        playerIds.addAll(talentPoints.keySet());
        playerIds.addAll(allocatedTalents.keySet());
        playerIds.addAll(milestoneChoices.keySet());

        ListTag players = new ListTag();
        for (UUID playerId : playerIds) {
            CompoundTag playerTag = new CompoundTag();
            playerTag.putString("uuid", playerId.toString());
            Map<ResourceLocation, Integer> points = proficiency.get(playerId);
            if (points != null && !points.isEmpty()) {
                playerTag.put("proficiency", saveProficiency(points));
            }
            CompoundTag bondTag = writeBondBonuses(bondBonuses.get(playerId));
            if (!bondTag.isEmpty()) {
                playerTag.put("bond_bonus", bondTag);
            }
            Integer passiveSlotBonus = passiveSlotBonuses.get(playerId);
            if (passiveSlotBonus != null && passiveSlotBonus != 0) {
                playerTag.putInt("passive_slot_bonus", passiveSlotBonus);
            }
            Integer activeSlotBonus = activeSlotBonuses.get(playerId);
            if (activeSlotBonus != null && activeSlotBonus != 0) {
                playerTag.putInt("active_slot_bonus", activeSlotBonus);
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
                playerTag.put("presets", writePresets(playerPresets));
            }
            PlayerSnapshot snapshot = snapshots.get(playerId);
            if (snapshot != null) {
                playerTag.put("snapshot", writeSnapshot(snapshot));
            }
            Integer level = riftLevels.get(playerId);
            if (level != null && level != 1) {
                playerTag.putInt("rift_level", level);
            }
            Integer exp = riftExp.get(playerId);
            if (exp != null && exp != 0) {
                playerTag.putInt("rift_exp", exp);
            }
            Integer talentPointsValue = talentPoints.get(playerId);
            if (talentPointsValue != null && talentPointsValue != 0) {
                playerTag.putInt("talent_points", talentPointsValue);
            }
            Map<ResourceLocation, Integer> talents = allocatedTalents.get(playerId);
            if (talents != null && !talents.isEmpty()) {
                playerTag.put("talents", saveProficiency(talents));
            }
            Map<Integer, ResourceLocation> milestones = milestoneChoices.get(playerId);
            if (milestones != null && !milestones.isEmpty()) {
                CompoundTag milestoneTag = new CompoundTag();
                milestones.forEach((milestoneLevel, option) -> milestoneTag.putString(
                        String.valueOf(milestoneLevel), option.toString()));
                playerTag.put("milestones", milestoneTag);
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

    public int getBondBonus(UUID playerId, ResourceLocation tagId) {
        Map<ResourceLocation, Integer> bonuses = bondBonuses.get(playerId);
        return bonuses == null ? 0 : bonuses.getOrDefault(tagId, 0);
    }

    public Map<ResourceLocation, Integer> getBondBonuses(UUID playerId) {
        Map<ResourceLocation, Integer> bonuses = bondBonuses.get(playerId);
        return bonuses == null ? Map.of() : Map.copyOf(bonuses);
    }

    /** 设置某标签的共鸣加值；0 表示移除该条记录。 */
    public void setBondBonus(UUID playerId, ResourceLocation tagId, int bonus) {
        if (bonus == 0) {
            Map<ResourceLocation, Integer> existing = bondBonuses.get(playerId);
            if (existing != null) {
                existing.remove(tagId);
                if (existing.isEmpty()) {
                    bondBonuses.remove(playerId);
                }
            }
        } else {
            bondBonuses.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(tagId, bonus);
        }
        setDirty();
    }

    /** 清除指定标签（tagId 为 null 时清除全部）的共鸣加值。 */
    public void clearBondBonuses(UUID playerId, ResourceLocation tagId) {
        if (tagId == null) {
            if (bondBonuses.remove(playerId) != null) {
                setDirty();
            }
            return;
        }
        Map<ResourceLocation, Integer> existing = bondBonuses.get(playerId);
        if (existing != null && existing.remove(tagId) != null) {
            if (existing.isEmpty()) {
                bondBonuses.remove(playerId);
            }
            setDirty();
        }
    }

    public int getPassiveSlotBonus(UUID playerId) {
        return passiveSlotBonuses.getOrDefault(playerId, 0);
    }

    public void setPassiveSlotBonus(UUID playerId, int bonus) {
        if (bonus == 0) {
            passiveSlotBonuses.remove(playerId);
        } else {
            passiveSlotBonuses.put(playerId, bonus);
        }
        setDirty();
    }

    public int getActiveSlotBonus(UUID playerId) {
        return activeSlotBonuses.getOrDefault(playerId, 0);
    }

    public void setActiveSlotBonus(UUID playerId, int bonus) {
        if (bonus == 0) {
            activeSlotBonuses.remove(playerId);
        } else {
            activeSlotBonuses.put(playerId, bonus);
        }
        setDirty();
    }

    public int getRiftLevel(UUID playerId) {
        int level = riftLevels.getOrDefault(playerId, 1);
        return Math.max(1, Math.min(ProgressionCatalog.levels().maxLevel(), level));
    }

    public void setRiftLevel(UUID playerId, int level) {
        int clamped = Math.max(1, Math.min(ProgressionCatalog.levels().maxLevel(), level));
        if (clamped == 1) {
            riftLevels.remove(playerId);
        } else {
            riftLevels.put(playerId, clamped);
        }
        setDirty();
    }

    public int getRiftExp(UUID playerId) {
        return Math.max(0, riftExp.getOrDefault(playerId, 0));
    }

    public void setRiftExp(UUID playerId, int exp) {
        int clamped = Math.max(0, exp);
        if (clamped == 0) {
            riftExp.remove(playerId);
        } else {
            riftExp.put(playerId, clamped);
        }
        setDirty();
    }

    /**
     * 增加副本经验并自动升级（每级发放配置的天赋点），返回本次提升的等级数。
     */
    public int addRiftExp(UUID playerId, int amount) {
        if (amount <= 0) {
            return 0;
        }
        ProgressionCatalog.LevelDef levels = ProgressionCatalog.levels();
        int level = getRiftLevel(playerId);
        if (level >= levels.maxLevel()) {
            return 0;
        }
        int exp = getRiftExp(playerId) + amount;
        int gained = 0;
        while (level < levels.maxLevel()) {
            int needed = Math.max(1, levels.expForNext(level));
            if (exp < needed) {
                break;
            }
            exp -= needed;
            level++;
            gained++;
            addTalentPoints(playerId, levels.talentPointsPerLevel());
        }
        if (level >= levels.maxLevel()) {
            exp = 0;
        }
        setRiftLevel(playerId, level);
        setRiftExp(playerId, exp);
        return gained;
    }

    public int getTalentPoints(UUID playerId) {
        return Math.max(0, talentPoints.getOrDefault(playerId, 0));
    }

    public void setTalentPoints(UUID playerId, int points) {
        int clamped = Math.max(0, points);
        if (clamped == 0) {
            talentPoints.remove(playerId);
        } else {
            talentPoints.put(playerId, clamped);
        }
        setDirty();
    }

    public void addTalentPoints(UUID playerId, int points) {
        if (points != 0) {
            setTalentPoints(playerId, getTalentPoints(playerId) + points);
        }
    }

    public Map<ResourceLocation, Integer> getAllocatedTalents(UUID playerId) {
        Map<ResourceLocation, Integer> map = allocatedTalents.get(playerId);
        return map == null ? Map.of() : Map.copyOf(map);
    }

    public int getTalentRank(UUID playerId, ResourceLocation talentId) {
        Map<ResourceLocation, Integer> map = allocatedTalents.get(playerId);
        return map == null ? 0 : map.getOrDefault(talentId, 0);
    }

    public void setTalentRank(UUID playerId, ResourceLocation talentId, int rank) {
        if (rank <= 0) {
            Map<ResourceLocation, Integer> map = allocatedTalents.get(playerId);
            if (map != null) {
                map.remove(talentId);
                if (map.isEmpty()) {
                    allocatedTalents.remove(playerId);
                }
            }
        } else {
            allocatedTalents.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(talentId, rank);
        }
        setDirty();
    }

    public ResourceLocation getMilestoneChoice(UUID playerId, int level) {
        Map<Integer, ResourceLocation> map = milestoneChoices.get(playerId);
        return map == null ? null : map.get(level);
    }

    public Map<Integer, ResourceLocation> getMilestoneChoices(UUID playerId) {
        Map<Integer, ResourceLocation> map = milestoneChoices.get(playerId);
        return map == null ? Map.of() : Map.copyOf(map);
    }

    public void setMilestoneChoice(UUID playerId, int level, ResourceLocation optionId) {
        if (optionId == null) {
            Map<Integer, ResourceLocation> map = milestoneChoices.get(playerId);
            if (map != null) {
                map.remove(level);
                if (map.isEmpty()) {
                    milestoneChoices.remove(playerId);
                }
            }
        } else {
            milestoneChoices.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(level, optionId);
        }
        setDirty();
    }

    /** 天赋洗点：清空基础天赋与里程碑选择，并返还已消耗的全部天赋点。 */
    public int resetTalents(UUID playerId) {
        int refunded = 0;
        Map<ResourceLocation, Integer> talents = allocatedTalents.remove(playerId);
        if (talents != null) {
            for (Map.Entry<ResourceLocation, Integer> entry : talents.entrySet()) {
                var definition = ProgressionCatalog.talent(entry.getKey());
                int cost = definition == null ? 1 : definition.costPerRank();
                refunded += Math.max(0, entry.getValue()) * cost;
            }
        }
        milestoneChoices.remove(playerId);
        if (refunded > 0) {
            addTalentPoints(playerId, refunded);
        }
        setDirty();
        return refunded;
    }

    /** 清空某玩家全部持久化进度（专精、装配、预设、共鸣加值、栏位加值）；不影响已保存的调试快照。 */
    public void clearPlayer(UUID playerId) {
        proficiency.remove(playerId);
        equippedPassives.remove(playerId);
        equippedActives.remove(playerId);
        presets.remove(playerId);
        bondBonuses.remove(playerId);
        passiveSlotBonuses.remove(playerId);
        activeSlotBonuses.remove(playerId);
        riftLevels.remove(playerId);
        riftExp.remove(playerId);
        talentPoints.remove(playerId);
        allocatedTalents.remove(playerId);
        milestoneChoices.remove(playerId);
        setDirty();
    }

    /** 把玩家当前进度状态保存为唯一一份快照（覆盖旧快照）。 */
    public void captureSnapshot(UUID playerId, int charmSlots) {
        Map<ResourceLocation, Integer> points = new HashMap<>();
        Map<ResourceLocation, Integer> storedPoints = proficiency.get(playerId);
        if (storedPoints != null) {
            storedPoints.forEach((trackId, value) -> {
                if (value != null && value > 0) {
                    points.put(trackId, value);
                }
            });
        }
        snapshots.put(playerId, new PlayerSnapshot(
                points,
                getEquippedPassives(playerId),
                getEquippedActives(playerId),
                getPresets(playerId),
                getBondBonuses(playerId),
                getPassiveSlotBonus(playerId),
                getActiveSlotBonus(playerId),
                charmSlots,
                getRiftLevel(playerId),
                getRiftExp(playerId),
                getTalentPoints(playerId),
                getAllocatedTalents(playerId),
                getMilestoneChoices(playerId)));
        setDirty();
    }

    public PlayerSnapshot getSnapshot(UUID playerId) {
        return snapshots.get(playerId);
    }

    public boolean hasSnapshot(UUID playerId) {
        return snapshots.containsKey(playerId);
    }

    /** 用快照整体替换该玩家的进度状态（不改变快照本身）；快照为空时返回 false。 */
    public boolean applySnapshot(UUID playerId, PlayerSnapshot snapshot) {
        if (snapshot == null) {
            return false;
        }
        if (snapshot.proficiency().isEmpty()) {
            proficiency.remove(playerId);
        } else {
            Map<ResourceLocation, Integer> points = new HashMap<>();
            snapshot.proficiency().forEach((trackId, value) -> {
                if (value != null && value > 0) {
                    points.put(trackId, value);
                }
            });
            if (points.isEmpty()) {
                proficiency.remove(playerId);
            } else {
                proficiency.put(playerId, points);
            }
        }
        if (snapshot.passives().isEmpty()) {
            equippedPassives.remove(playerId);
        } else {
            equippedPassives.put(playerId, new ArrayList<>(snapshot.passives()));
        }
        if (snapshot.actives().isEmpty()) {
            equippedActives.remove(playerId);
        } else {
            equippedActives.put(playerId, new ArrayList<>(snapshot.actives()));
        }
        if (snapshot.presets().isEmpty()) {
            presets.remove(playerId);
        } else {
            presets.put(playerId, new ArrayList<>(snapshot.presets()));
        }
        Map<ResourceLocation, Integer> bonuses = new HashMap<>();
        snapshot.bondBonuses().forEach((tagId, value) -> {
            if (value != null && value != 0) {
                bonuses.put(tagId, value);
            }
        });
        if (bonuses.isEmpty()) {
            bondBonuses.remove(playerId);
        } else {
            bondBonuses.put(playerId, bonuses);
        }
        if (snapshot.passiveSlotBonus() == 0) {
            passiveSlotBonuses.remove(playerId);
        } else {
            passiveSlotBonuses.put(playerId, snapshot.passiveSlotBonus());
        }
        if (snapshot.activeSlotBonus() == 0) {
            activeSlotBonuses.remove(playerId);
        } else {
            activeSlotBonuses.put(playerId, snapshot.activeSlotBonus());
        }
        setRiftLevel(playerId, snapshot.riftLevel());
        setRiftExp(playerId, snapshot.riftExp());
        setTalentPoints(playerId, snapshot.talentPoints());
        if (snapshot.allocatedTalents().isEmpty()) {
            allocatedTalents.remove(playerId);
        } else {
            allocatedTalents.put(playerId, new HashMap<>(snapshot.allocatedTalents()));
        }
        if (snapshot.milestoneChoices().isEmpty()) {
            milestoneChoices.remove(playerId);
        } else {
            milestoneChoices.put(playerId, new HashMap<>(snapshot.milestoneChoices()));
        }
        setDirty();
        return true;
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

    private static Map<ResourceLocation, Integer> readProficiency(CompoundTag profTag) {
        Map<ResourceLocation, Integer> points = new HashMap<>();
        for (String key : profTag.getAllKeys()) {
            int value;
            if (profTag.contains(key, Tag.TAG_INT)) {
                value = profTag.getInt(key);
            } else if (profTag.contains(key, Tag.TAG_DOUBLE)) {
                value = (int) Math.round(profTag.getDouble(key));
            } else if (profTag.contains(key, Tag.TAG_FLOAT)) {
                value = Math.round(profTag.getFloat(key));
            } else {
                continue;
            }
            if (value <= 0) {
                continue;
            }
            ResourceLocation trackId = ResourceLocation.tryParse(key);
            if (trackId != null) {
                points.put(trackId, value);
            }
        }
        return points;
    }

    private static Map<ResourceLocation, Integer> readBondBonuses(CompoundTag bondTag) {
        Map<ResourceLocation, Integer> bonuses = new HashMap<>();
        for (String key : bondTag.getAllKeys()) {
            if (!bondTag.contains(key, Tag.TAG_INT)) {
                continue;
            }
            int bonus = bondTag.getInt(key);
            ResourceLocation tagId = ResourceLocation.tryParse(key);
            if (tagId != null && bonus != 0) {
                bonuses.put(tagId, bonus);
            }
        }
        return bonuses;
    }

    private static CompoundTag writeBondBonuses(Map<ResourceLocation, Integer> bonuses) {
        CompoundTag bondTag = new CompoundTag();
        if (bonuses != null) {
            bonuses.forEach((tagId, bonus) -> {
                if (bonus != null && bonus != 0) {
                    bondTag.putInt(tagId.toString(), bonus);
                }
            });
        }
        return bondTag;
    }

    private static List<SkillPreset> readPresets(ListTag presetList) {
        List<SkillPreset> loadedPresets = new ArrayList<>();
        if (presetList.isEmpty()) {
            return loadedPresets;
        }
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
        return loadedPresets;
    }

    private static ListTag writePresets(List<SkillPreset> presetList) {
        ListTag list = new ListTag();
        for (SkillPreset preset : presetList) {
            CompoundTag presetTag = new CompoundTag();
            presetTag.putInt("id", preset.id());
            presetTag.putString("name", preset.name());
            presetTag.put("passives", saveLocations(preset.loadout().passives()));
            presetTag.put("actives", saveLocations(preset.loadout().actives()));
            list.add(presetTag);
        }
        return list;
    }

    private static PlayerSnapshot readSnapshot(CompoundTag tag) {
        Map<Integer, ResourceLocation> milestones = new HashMap<>();
        CompoundTag milestoneTag = tag.getCompound("milestones");
        for (String key : milestoneTag.getAllKeys()) {
            try {
                ResourceLocation option = ResourceLocation.tryParse(milestoneTag.getString(key));
                if (option != null) {
                    milestones.put(Integer.parseInt(key), option);
                }
            } catch (NumberFormatException ignored) {
                // 忽略损坏的里程碑记录
            }
        }
        return new PlayerSnapshot(
                readProficiency(tag.getCompound("proficiency")),
                readLocations(tag.getList("passives", Tag.TAG_STRING)),
                readLocations(tag.getList("actives", Tag.TAG_STRING)),
                readPresets(tag.getList("presets", Tag.TAG_COMPOUND)),
                readBondBonuses(tag.getCompound("bond_bonus")),
                tag.getInt("passive_slot_bonus"),
                tag.getInt("active_slot_bonus"),
                tag.getInt("charm_slots"),
                Math.max(1, tag.getInt("rift_level")),
                Math.max(0, tag.getInt("rift_exp")),
                Math.max(0, tag.getInt("talent_points")),
                readProficiency(tag.getCompound("talents")),
                milestones);
    }

    private static CompoundTag writeSnapshot(PlayerSnapshot snapshot) {
        CompoundTag tag = new CompoundTag();
        CompoundTag profTag = saveProficiency(snapshot.proficiency());
        if (!profTag.isEmpty()) {
            tag.put("proficiency", profTag);
        }
        tag.put("passives", saveLocations(snapshot.passives()));
        tag.put("actives", saveLocations(snapshot.actives()));
        tag.put("presets", writePresets(snapshot.presets()));
        CompoundTag bondTag = writeBondBonuses(snapshot.bondBonuses());
        if (!bondTag.isEmpty()) {
            tag.put("bond_bonus", bondTag);
        }
        tag.putInt("passive_slot_bonus", snapshot.passiveSlotBonus());
        tag.putInt("active_slot_bonus", snapshot.activeSlotBonus());
        tag.putInt("charm_slots", snapshot.charmSlots());
        tag.putInt("rift_level", snapshot.riftLevel());
        tag.putInt("rift_exp", snapshot.riftExp());
        tag.putInt("talent_points", snapshot.talentPoints());
        CompoundTag talents = saveProficiency(snapshot.allocatedTalents());
        if (!talents.isEmpty()) {
            tag.put("talents", talents);
        }
        if (!snapshot.milestoneChoices().isEmpty()) {
            CompoundTag milestones = new CompoundTag();
            snapshot.milestoneChoices().forEach((level, option) ->
                    milestones.putString(String.valueOf(level), option.toString()));
            tag.put("milestones", milestones);
        }
        return tag;
    }
}
