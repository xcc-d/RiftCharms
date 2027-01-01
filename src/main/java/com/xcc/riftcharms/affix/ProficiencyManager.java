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
 * <p>熟练度不再绑定流派，而是按奔跑、战斗、受伤、进食、挖矿、农耕、建造等进度条分别累计整数经验；
 * 行为权重与等级阈值全部来自数据表，点数按玩家持久化在 {@link PlayerProgressData}。
 * 满级后经验值固定为满级阈值，不再继续增长。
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
        return table.levelForPoints(getPoints(player, trackId));
    }

    /** 玩家某条熟练度当前经验值（整数，且不超过满级阈值）。 */
    public static int getPoints(ServerPlayer player, ResourceLocation trackId) {
        ProficiencyTable table = ProficiencyTables.get(trackId);
        MinecraftServer server = player.getServer();
        if (table == null || server == null) {
            return 0;
        }
        int stored = PlayerProgressData.get(server).getProficiencyPoints(player.getUUID(), trackId);
        return Math.min(Math.max(0, stored), table.maxThreshold());
    }

    /** 所有熟练度轨道当前等级之和（天赋树节点门槛使用，初始为 7 条轨道各 Lv.1）。 */
    public static int totalLevel(ServerPlayer player) {
        int total = 0;
        for (ResourceLocation trackId : ProficiencyTables.tables().keySet()) {
            total += getLevel(player, trackId);
        }
        return total;
    }

    /** 所有熟练度轨道满级时的等级之和（用于面板显示上限）。 */
    public static int maxTotalLevel() {
        int total = 0;
        for (ProficiencyTable table : ProficiencyTables.tables().values()) {
            total += table.maxLevel();
        }
        return total;
    }

    /** 登录时将旧存档超出当前满级阈值的点数收敛到上限（并将负数归零）。 */
    public static void clampAll(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        for (Map.Entry<ResourceLocation, ProficiencyTable> entry : ProficiencyTables.tables().entrySet()) {
            int max = entry.getValue().maxThreshold();
            int stored = data.getProficiencyPoints(player.getUUID(), entry.getKey());
            if (stored > max) {
                data.setProficiencyPoints(player.getUUID(), entry.getKey(), max);
            } else if (stored < 0) {
                data.setProficiencyPoints(player.getUUID(), entry.getKey(), 0);
            }
        }
    }

    /** 按所有已加载的进度表权重累计一次整数行为经验。 */
    public static void award(ServerPlayer player, ProficiencyAction action, int units) {        if (units <= 0) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        for (Map.Entry<ResourceLocation, ProficiencyTable> entry : ProficiencyTables.tables().entrySet()) {
            ProficiencyTable table = entry.getValue();
            int weight = table.pointsForAction(action);
            if (weight <= 0) {
                continue;
            }
            long gained = (long) weight * units;
            if (gained > 0) {
                int bounded = (int) Math.min(Integer.MAX_VALUE, gained);
                addPoints(player, data, entry.getKey(), table, bounded);
            }
        }
    }

    private static void addPoints(ServerPlayer player, PlayerProgressData data,
                                  ResourceLocation trackId, ProficiencyTable table, int gained) {
        int max = table.maxThreshold();
        int beforeStored = data.getProficiencyPoints(player.getUUID(), trackId);
        int before = Math.min(Math.max(0, beforeStored), max);
        if (before >= max) {
            if (beforeStored > max) {
                data.setProficiencyPoints(player.getUUID(), trackId, max);
            }
            return;
        }
        int after = (int) Math.min((long) max, (long) before + gained);
        if (after == before) {
            return;
        }
        data.setProficiencyPoints(player.getUUID(), trackId, after);
        int beforeLevel = table.levelForPoints(before);
        int afterLevel = table.levelForPoints(after);
        if (afterLevel > beforeLevel) {
            RiftCharms.LOGGER.debug("Proficiency {} for {} reached level {}",
                    trackId, player.getGameProfile().getName(), afterLevel);
        }
    }
}
