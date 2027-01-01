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
 * <p>熟练度不再绑定流派，而是按奔跑、战斗、受伤、进食、挖矿等进度条分别累计；
 * 行为权重与等级阈值全部来自数据表，点数按玩家持久化在 {@link PlayerProgressData}。
 */
public final class ProficiencyManager {

    private ProficiencyManager() {
    }

    /** 玩家某条熟练度当前等级；未配置该进度表时返回 0。 */
    public static int getLevel(ServerPlayer player, ResourceLocation trackId) {
        ProficiencyTable table = ProficiencyTables.get(trackId);
        if (table == null) {
            return 0;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 1;
        }
        double points = PlayerProgressData.get(server)
                .getProficiencyPoints(player.getUUID(), trackId);
        return table.levelForPoints(points);
    }

    public static double getPoints(ServerPlayer player, ResourceLocation trackId) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0.0;
        }
        return PlayerProgressData.get(server).getProficiencyPoints(player.getUUID(), trackId);
    }

    /** 按所有已加载的进度表权重累计一次行为经验。 */
    public static void award(ServerPlayer player, ProficiencyAction action, double baseAmount) {
        if (baseAmount <= 0.0) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        for (Map.Entry<ResourceLocation, ProficiencyTable> entry : ProficiencyTables.tables().entrySet()) {
            ProficiencyTable table = entry.getValue();
            double gained = table.pointsForAction(action) * baseAmount;
            if (gained > 0.0) {
                addPoints(player, data, entry.getKey(), table, gained);
            }
        }
    }

    private static void addPoints(ServerPlayer player, PlayerProgressData data,
                                  ResourceLocation trackId, ProficiencyTable table, double gained) {
        double before = data.getProficiencyPoints(player.getUUID(), trackId);
        double after = before + gained;
        data.setProficiencyPoints(player.getUUID(), trackId, after);
        int beforeLevel = table.levelForPoints(before);
        int afterLevel = table.levelForPoints(after);
        if (afterLevel > beforeLevel) {
            RiftCharms.LOGGER.debug("Proficiency {} for {} reached level {}",
                    trackId, player.getGameProfile().getName(), afterLevel);
        }
    }
}
