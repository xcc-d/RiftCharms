package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.ActiveSkillDefinition;
import com.xcc.riftcharms.data.PassiveDefinition;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 命名技能预设保存、读取与删除（roadmap P0-T07）：
 * 保存当前被动/主动装配；读取时校验解锁、栏位上限与同级唯一后整体替换并重算效果。
 */
public final class SkillPresets {

    /** 预设名称最大字符数（按 Unicode 码点计）。 */
    public static final int MAX_NAME_LENGTH = 32;

    private SkillPresets() {
    }

    public static boolean save(ServerPlayer player, String rawName) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        String name = sanitizeName(rawName);
        if (name.isEmpty()) {
            name = "预设 " + (data.getPresets(player.getUUID()).size() + 1);
        }
        PlayerProgressData.SkillLoadout loadout = new PlayerProgressData.SkillLoadout(
                data.getEquippedPassives(player.getUUID()),
                data.getEquippedActives(player.getUUID()));
        data.savePreset(player.getUUID(), name, loadout);
        return true;
    }

    public static boolean load(ServerPlayer player, int presetId) {
        if (com.xcc.riftcharms.dungeon.DungeonManager.isInDungeon(player)) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        PlayerProgressData.SkillPreset preset = data.getPreset(player.getUUID(), presetId);
        if (preset == null) {
            return false;
        }
        PlayerProgressData.SkillLoadout loadout = preset.loadout();
        if (!isValidPassives(player, loadout.passives()) || !isValidActives(player, loadout.actives())) {
            return false;
        }
        data.setEquippedPassives(player.getUUID(), loadout.passives());
        data.setEquippedActives(player.getUUID(), loadout.actives());
        ThresholdEffectManager.reconcile(player);
        return true;
    }

    public static boolean delete(ServerPlayer player, int presetId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        return PlayerProgressData.get(server).deletePreset(player.getUUID(), presetId);
    }

    public static String sanitizeName(String rawName) {
        if (rawName == null) {
            return "";
        }
        String name = rawName.trim();
        int codePoints = name.codePointCount(0, name.length());
        if (codePoints > MAX_NAME_LENGTH) {
            int end = name.offsetByCodePoints(0, MAX_NAME_LENGTH);
            name = name.substring(0, end).trim();
        }
        return name;
    }

    private static boolean isValidPassives(ServerPlayer player, List<ResourceLocation> ids) {
        if (ids.size() > PassiveSelection.slotLimit(player)) {
            return false;
        }
        Set<ResourceLocation> seen = new HashSet<>();
        Set<Integer> usedLevels = new HashSet<>();
        for (ResourceLocation id : ids) {
            if (!seen.add(id)) {
                return false;
            }
            PassiveDefinition definition = PassiveCatalog.get(id);
            if (definition == null || !PassiveEffects.isUnlocked(player, definition)) {
                return false;
            }
            if (!usedLevels.add(definition.level())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidActives(ServerPlayer player, List<ResourceLocation> ids) {
        if (ids.size() > ActiveSkillSelection.slotLimit(player)) {
            return false;
        }
        Set<ResourceLocation> seen = new HashSet<>();
        for (ResourceLocation id : ids) {
            if (!seen.add(id)) {
                return false;
            }
            ActiveSkillDefinition definition = ActiveSkillCatalog.get(id);
            if (definition == null || !ActiveSkillSelection.isUnlocked(player, definition)) {
                return false;
            }
        }
        return true;
    }
}
