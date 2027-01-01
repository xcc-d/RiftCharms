package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.ActiveSkillDefinition;
import com.xcc.riftcharms.data.PassiveDefinition;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 技能预设保存与读取（roadmap P0-T07）：记录当前被动/主动装配方案，读取时校验解锁与栏位上限。
 */
public final class SkillPresets {

    /** 预设槽数量（0..2）。 */
    public static final int SLOT_COUNT = 3;

    private SkillPresets() {
    }

    public static boolean save(ServerPlayer player, int slot) {
        MinecraftServer server = player.getServer();
        if (server == null || slot < 0 || slot >= SLOT_COUNT) {
            return false;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        data.savePreset(player.getUUID(), slot, new PlayerProgressData.SkillLoadout(
                data.getEquippedPassives(player.getUUID()),
                data.getEquippedActives(player.getUUID())));
        return true;
    }

    public static boolean load(ServerPlayer player, int slot) {
        MinecraftServer server = player.getServer();
        if (server == null || slot < 0 || slot >= SLOT_COUNT) {
            return false;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        PlayerProgressData.SkillLoadout loadout = data.getPreset(player.getUUID(), slot);
        if (loadout == null) {
            return false;
        }
        if (!isValidPassives(player, loadout.passives()) || !isValidActives(player, loadout.actives())) {
            return false;
        }
        data.setEquippedPassives(player.getUUID(), loadout.passives());
        data.setEquippedActives(player.getUUID(), loadout.actives());
        ThresholdEffectManager.reconcile(player);
        return true;
    }

    private static boolean isValidPassives(ServerPlayer player, List<ResourceLocation> ids) {
        if (ids.size() > PassiveSelection.slotLimit()) {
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
        if (ids.size() > ActiveSkillSelection.slotLimit()) {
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
