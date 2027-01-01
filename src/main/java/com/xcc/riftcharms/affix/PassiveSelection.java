package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.PassiveDefinition;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 被动装配校验与切换（design D4.3 / D5.2，roadmap P0-T06 / P0-T07）。
 *
 * <p>规则：熟练度达标解锁；被动栏位上限占位 2（上限占位 4 待局外成长接入）；
 * 同一熟练度等级全局最多生效 1 个（跨进度条互斥）。
 * 进入本模组地牢后的配置锁定待 P0-T08 地牢维度落地时接入。
 */
public final class PassiveSelection {

    /** 初始被动栏位数量（占位，待测试调整；上限占位 4 由局外成长解锁）。 */
    public static final int INITIAL_SLOTS = 2;

    private PassiveSelection() {
    }

    public static int slotLimit() {
        return INITIAL_SLOTS;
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

    /** 切换被动装配状态；返回是否发生了变更。 */
    public static boolean toggle(ServerPlayer player, ResourceLocation passiveId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        PassiveDefinition definition = PassiveCatalog.get(passiveId);
        if (definition == null) {
            return false;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ResourceLocation> equipped = data.getEquippedPassives(player.getUUID());
        if (equipped.contains(passiveId)) {
            data.unequipPassive(player.getUUID(), passiveId);
            ThresholdEffectManager.reconcile(player);
            return true;
        }
        if (!PassiveEffects.isUnlocked(player, definition)) {
            return false;
        }
        if (equipped.size() >= slotLimit()) {
            return false;
        }
        for (ResourceLocation existingId : equipped) {
            PassiveDefinition existing = PassiveCatalog.get(existingId);
            if (existing != null && existing.level() == definition.level()) {
                return false;
            }
        }
        data.equipPassive(player.getUUID(), passiveId);
        ThresholdEffectManager.reconcile(player);
        return true;
    }
}
