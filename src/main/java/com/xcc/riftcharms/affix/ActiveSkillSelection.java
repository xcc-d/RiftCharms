package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.ActiveSkillDefinition;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 主动技能装配校验与切换（design D5.3，roadmap P0-T07）。
 *
 * <p>规则：熟练度达标解锁；主动按键位初始占位 2（上限占位 3 待局外成长接入）。
 * 当前阶段仅完成装配与预设，主动技能实际按键释放待后续任务接入。
 */
public final class ActiveSkillSelection {

    /** 初始主动技能按键位（占位，待测试调整；上限占位 3）。 */
    public static final int INITIAL_SLOTS = 2;

    private ActiveSkillSelection() {
    }

    public static int slotLimit() {
        return INITIAL_SLOTS;
    }

    public static boolean isUnlocked(ServerPlayer player, ActiveSkillDefinition definition) {
        return ProficiencyManager.getLevel(player, definition.proficiency()) >= definition.level();
    }

    public static boolean isEquipped(ServerPlayer player, ResourceLocation skillId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        return PlayerProgressData.get(server).getEquippedActives(player.getUUID()).contains(skillId);
    }

    /** 清理已失效（配置被删除或不再解锁）的已装配主动技能。 */
    public static void pruneInvalid(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> current = data.getEquippedActives(player.getUUID());
        List<ResourceLocation> valid = current.stream()
                .filter(id -> {
                    ActiveSkillDefinition definition = ActiveSkillCatalog.get(id);
                    return definition != null && isUnlocked(player, definition);
                })
                .toList();
        if (!valid.equals(current)) {
            data.setEquippedActives(player.getUUID(), valid);
        }
    }

    public static boolean toggle(ServerPlayer player, ResourceLocation skillId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        ActiveSkillDefinition definition = ActiveSkillCatalog.get(skillId);
        if (definition == null) {
            return false;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> equipped = data.getEquippedActives(player.getUUID());
        if (equipped.contains(skillId)) {
            data.unequipActive(player.getUUID(), skillId);
            return true;
        }
        if (!isUnlocked(player, definition) || equipped.size() >= slotLimit()) {
            return false;
        }
        data.equipActive(player.getUUID(), skillId);
        return true;
    }
}
