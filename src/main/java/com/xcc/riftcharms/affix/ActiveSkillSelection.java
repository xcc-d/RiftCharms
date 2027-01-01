package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.ActiveSkillDefinition;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 主动技能装配校验与切换（design D5.3，roadmap P0-T07）。
 *
 * <p>规则：熟练度达标解锁；主动按键位初始占位 2、上限占位 3（栏位加值持久化在 {@link PlayerProgressData}）；
 * 只受按键位上限约束，不做同级唯一。当前阶段仅完成装配与预设，主动技能实际按键释放待后续任务接入。
 */
public final class ActiveSkillSelection {

    /** 初始主动技能按键位（占位，待测试调整；上限占位 3）。 */
    public static final int INITIAL_SLOTS = 2;

    /** 主动按键位上限（占位，待测试调整）。 */
    public static final int MAX_SLOTS = 3;

    private ActiveSkillSelection() {
    }

    /** 初始栏位常量（不区分玩家）。 */
    public static int slotLimit() {
        return INITIAL_SLOTS;
    }

    /** 该玩家当前的主动按键位上限（初始 + 栏位加值，夹在 0..{@link #MAX_SLOTS}）。 */
    public static int slotLimit(ServerPlayer player) {
        if (player == null) {
            return INITIAL_SLOTS;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return INITIAL_SLOTS;
        }
        int bonus = PlayerProgressData.get(server).getActiveSlotBonus(player.getUUID());
        return Math.max(0, Math.min(MAX_SLOTS, INITIAL_SLOTS + bonus));
    }

    public static boolean isUnlocked(ServerPlayer player, ActiveSkillDefinition definition) {
        if (ProficiencyManager.getLevel(player, definition.proficiency()) < definition.level()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        int riftLevel = server == null ? 1
                : PlayerProgressData.get(server).getRiftLevel(player.getUUID());
        return riftLevel >= definition.requiredRiftLevel();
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

    /** 装配主动技能：校验存在、未重复、已解锁与按键位上限。 */
    public static SkillEquipResult equip(ServerPlayer player, ResourceLocation skillId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        if (com.xcc.riftcharms.dungeon.DungeonManager.isInDungeon(player)) {
            return SkillEquipResult.LOCKED;
        }
        ActiveSkillDefinition definition = ActiveSkillCatalog.get(skillId);
        if (definition == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> equipped = data.getEquippedActives(player.getUUID());
        if (equipped.contains(skillId)) {
            return SkillEquipResult.ALREADY_EQUIPPED;
        }
        if (!isUnlocked(player, definition)) {
            return SkillEquipResult.NOT_UNLOCKED;
        }
        if (equipped.size() >= slotLimit(player)) {
            return SkillEquipResult.SLOTS_FULL;
        }
        data.equipActive(player.getUUID(), skillId);
        return SkillEquipResult.SUCCESS;
    }

    /** 卸下主动技能。 */
    public static SkillEquipResult unequip(ServerPlayer player, ResourceLocation skillId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        if (com.xcc.riftcharms.dungeon.DungeonManager.isInDungeon(player)) {
            return SkillEquipResult.LOCKED;
        }
        if (ActiveSkillCatalog.get(skillId) == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        if (!data.getEquippedActives(player.getUUID()).contains(skillId)) {
            return SkillEquipResult.NOT_EQUIPPED;
        }
        data.unequipActive(player.getUUID(), skillId);
        return SkillEquipResult.SUCCESS;
    }

    public static boolean toggle(ServerPlayer player, ResourceLocation skillId) {
        if (isEquipped(player, skillId)) {
            return unequip(player, skillId) == SkillEquipResult.SUCCESS;
        }
        return equip(player, skillId) == SkillEquipResult.SUCCESS;
    }

    /**
     * 把已装配主动技能裁剪到当前按键位上限内（从列表末尾开始卸下），返回被卸下的技能 ID。
     */
    public static List<ResourceLocation> trimToSlotLimit(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return List.of();
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> equipped = data.getEquippedActives(player.getUUID());
        int limit = slotLimit(player);
        if (equipped.size() <= limit) {
            return List.of();
        }
        List<ResourceLocation> kept = new ArrayList<>(equipped.subList(0, limit));
        List<ResourceLocation> removed = new ArrayList<>(equipped.subList(limit, equipped.size()));
        data.setEquippedActives(player.getUUID(), kept);
        return removed;
    }
}
