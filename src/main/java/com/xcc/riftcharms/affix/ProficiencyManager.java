package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ProficiencyAction;
import com.xcc.riftcharms.data.ProficiencyTable;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 熟练度累计与等级判定（design D4.1、D9.6，roadmap P0-T06）。
 *
 * <p>行为权重与等级阈值全部来自数据表；点数按玩家持久化在 {@link PlayerProgressData}。
 */
public final class ProficiencyManager {

    private ProficiencyManager() {
    }

    /** 玩家某流派当前熟练度等级；未配置熟练度表时返回 0。 */
    public static int getLevel(ServerPlayer player, ResourceLocation schoolId) {
        ProficiencyTable table = ProficiencyTables.get(schoolId);
        if (table == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 1;
        }
        double points = PlayerProgressData.get(server)
                .getProficiencyPoints(player.getUUID(), schoolId);
        return table.levelForPoints(points);
    }

    public static double getPoints(ServerPlayer player, ResourceLocation schoolId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0.0;
        }
        return PlayerProgressData.get(server).getProficiencyPoints(player.getUUID(), schoolId);
    }

    /** 近战造成伤害时累计熟练度（按各流派表的行为权重与低血量阈值结算）。 */
    public static void awardDamage(ServerPlayer player, float damage) {
        if (damage <= 0.0F) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        double healthRatio = healthRatio(player);
        for (Map.Entry<ResourceLocation, ProficiencyTable> entry : ProficiencyTables.tables().entrySet()) {
            ProficiencyTable table = entry.getValue();
            double gained = table.pointsForAction(ProficiencyAction.MELEE_DAMAGE) * damage;
            if (healthRatio <= table.lowHealthRatio()) {
                gained += table.pointsForAction(ProficiencyAction.LOW_HEALTH_DAMAGE) * damage;
            }
            addPoints(player, data, entry.getKey(), table, gained);
        }
    }

    /** 低血量击杀时累计熟练度。 */
    public static void awardLowHealthKill(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        double healthRatio = healthRatio(player);
        for (Map.Entry<ResourceLocation, ProficiencyTable> entry : ProficiencyTables.tables().entrySet()) {
            ProficiencyTable table = entry.getValue();
            if (healthRatio > table.lowHealthRatio()) {
                continue;
            }
            double gained = table.pointsForAction(ProficiencyAction.LOW_HEALTH_KILL);
            addPoints(player, data, entry.getKey(), table, gained);
        }
    }

    private static double healthRatio(ServerPlayer player) {
        float maxHealth = player.getMaxHealth();
        return maxHealth <= 0.0F ? 0.0 : player.getHealth() / maxHealth;
    }

    private static void addPoints(ServerPlayer player, PlayerProgressData data,
                                  ResourceLocation schoolId, ProficiencyTable table, double gained) {
        if (gained <= 0.0) {
            return;
        }
        double before = data.getProficiencyPoints(player.getUUID(), schoolId);
        double after = before + gained;
        data.setProficiencyPoints(player.getUUID(), schoolId, after);
        int beforeLevel = table.levelForPoints(before);
        int afterLevel = table.levelForPoints(after);
        if (afterLevel > beforeLevel) {
            RiftCharms.LOGGER.debug("Proficiency {} for {} reached level {}",
                    schoolId, player.getGameProfile().getName(), afterLevel);
        }
    }
}
