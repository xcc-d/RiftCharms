package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.PassiveDefinition;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 被动装配校验与切换（design D4.3 / D5.2，roadmap P0-T06 / P0-T07）。
 *
 * <p>规则：熟练度达标解锁；被动栏位初始占位 2、上限占位 4（栏位加值持久化在 {@link PlayerProgressData}，
 * 供调试命令与后续局外成长共用）；同一熟练度等级全局最多生效 1 个（跨进度条互斥）。
 * 进入本模组地牢后的配置锁定待 P0-T08 地牢维度落地时接入。
 */
public final class PassiveSelection {

    /** 初始被动栏位数量（占位，待测试调整；上限占位 4 由局外成长解锁）。 */
    public static final int INITIAL_SLOTS = 2;

    /** 被动栏位上限（占位，待测试调整）。 */
    public static final int MAX_SLOTS = 4;

    private PassiveSelection() {
    }

    /** 初始栏位常量（不区分玩家）。 */
    public static int slotLimit() {
        return INITIAL_SLOTS;
    }

    /** 该玩家当前的被动栏位上限（初始 + 栏位加值，夹在 0..{@link #MAX_SLOTS}）。 */
    public static int slotLimit(ServerPlayer player) {
        if (player == null) {
            return INITIAL_SLOTS;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return INITIAL_SLOTS;
        }
        int bonus = PlayerProgressData.get(server).getPassiveSlotBonus(player.getUUID());
        return Math.max(0, Math.min(MAX_SLOTS, INITIAL_SLOTS + bonus));
    }

    public static boolean isEquipped(ServerPlayer player, ResourceLocation passiveId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        return PlayerProgressData.get(server).getEquippedPassives(player.getUUID()).contains(passiveId);
    }

    public static boolean isActive(ServerPlayer player, ResourceLocation passiveId) {
        PassiveDefinition definition = PassiveCatalog.get(passiveId);
        return definition != null && isEquipped(player, passiveId) && PassiveEffects.isUnlocked(player, definition);
    }

    /** 清理已失效（配置被删除或不再解锁）的已装配被动。 */
    public static void pruneInvalid(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> current = data.getEquippedPassives(player.getUUID());
        List<ResourceLocation> valid = current.stream()
                .filter(id -> {
                    PassiveDefinition definition = PassiveCatalog.get(id);
                    return definition != null && PassiveEffects.isUnlocked(player, definition);
                })
                .toList();
        if (!valid.equals(current)) {
            data.setEquippedPassives(player.getUUID(), valid);
        }
    }

    /** 装配被动：校验存在、未重复、已解锁、栏位上限与同级唯一；成功后重算效果。 */
    public static SkillEquipResult equip(ServerPlayer player, ResourceLocation passiveId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        if (com.xcc.riftcharms.dungeon.DungeonManager.isInDungeon(player)) {
            return SkillEquipResult.LOCKED;
        }
        PassiveDefinition definition = PassiveCatalog.get(passiveId);
        if (definition == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> equipped = data.getEquippedPassives(player.getUUID());
        if (equipped.contains(passiveId)) {
            return SkillEquipResult.ALREADY_EQUIPPED;
        }
        if (!PassiveEffects.isUnlocked(player, definition)) {
            return SkillEquipResult.NOT_UNLOCKED;
        }
        if (equipped.size() >= slotLimit(player)) {
            return SkillEquipResult.SLOTS_FULL;
        }
        for (ResourceLocation existingId : equipped) {
            PassiveDefinition existing = PassiveCatalog.get(existingId);
            if (existing != null && existing.level() == definition.level()) {
                return SkillEquipResult.SAME_LEVEL_CONFLICT;
            }
        }
        data.equipPassive(player.getUUID(), passiveId);
        ThresholdEffectManager.reconcile(player);
        return SkillEquipResult.SUCCESS;
    }

    /** 卸下被动；成功后重算效果。 */
    public static SkillEquipResult unequip(ServerPlayer player, ResourceLocation passiveId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        if (com.xcc.riftcharms.dungeon.DungeonManager.isInDungeon(player)) {
            return SkillEquipResult.LOCKED;
        }
        if (PassiveCatalog.get(passiveId) == null) {
            return SkillEquipResult.UNKNOWN_ID;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        if (!data.getEquippedPassives(player.getUUID()).contains(passiveId)) {
            return SkillEquipResult.NOT_EQUIPPED;
        }
        data.unequipPassive(player.getUUID(), passiveId);
        ThresholdEffectManager.reconcile(player);
        return SkillEquipResult.SUCCESS;
    }

    /** 切换被动装配状态；返回是否发生了变更。 */
    public static boolean toggle(ServerPlayer player, ResourceLocation passiveId) {
        if (isEquipped(player, passiveId)) {
            return unequip(player, passiveId) == SkillEquipResult.SUCCESS;
        }
        return equip(player, passiveId) == SkillEquipResult.SUCCESS;
    }

    /**
     * 把已装配被动裁剪到当前栏位上限内（从列表末尾开始卸下），返回被卸下的被动 ID。
     * 栏位上限降低（如调试命令缩减栏位）后调用，并重算效果。
     */
    public static List<ResourceLocation> trimToSlotLimit(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return List.of();
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> equipped = data.getEquippedPassives(player.getUUID());
        int limit = slotLimit(player);
        if (equipped.size() <= limit) {
            return List.of();
        }
        List<ResourceLocation> kept = new ArrayList<>(equipped.subList(0, limit));
        List<ResourceLocation> removed = new ArrayList<>(equipped.subList(limit, equipped.size()));
        data.setEquippedPassives(player.getUUID(), kept);
        ThresholdEffectManager.reconcile(player);
        return removed;
    }
}
