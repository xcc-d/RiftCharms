package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 单条熟练度进度表，对应 {@code data/<namespace>/proficiency/<track>.json}（design D9.6）。
 *
 * <p>熟练度不再绑定流派，每条进度对应一种行为来源（奔跑、战斗、受伤、进食、挖矿等）。
 * {@code level_thresholds} 按等级从低到高列出晋升所需累计点数（索引 0 为 Lv.1）；
 * {@code action_points} 配置每种行为每次触发获得的熟练度权重，未列出的行为不计点。
 * 当前数值均为占位，待平衡调整。
 */
public record ProficiencyTable(List<Double> levelThresholds,
                               Map<ProficiencyAction, Double> actionPoints) {

    public static final Codec<ProficiencyTable> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.listOf().fieldOf("level_thresholds").forGetter(ProficiencyTable::levelThresholds),
            Codec.unboundedMap(ProficiencyAction.CODEC, Codec.DOUBLE)
                    .fieldOf("action_points")
                    .forGetter(ProficiencyTable::actionPoints)
    ).apply(instance, ProficiencyTable::new));

    public ProficiencyTable {
        if (levelThresholds.isEmpty()) {
            throw new IllegalArgumentException("level_thresholds must not be empty");
        }
        List<Double> sorted = new ArrayList<>(levelThresholds);
        Collections.sort(sorted);
        levelThresholds = List.copyOf(sorted);
        actionPoints = Map.copyOf(actionPoints);
    }

    /** 累计点数对应的等级（从 Lv.1 起）。 */
    public int levelForPoints(double points) {
        int level = 1;
        for (int i = 1; i < levelThresholds.size(); i++) {
            if (points >= levelThresholds.get(i)) {
                level = i + 1;
            } else {
                break;
            }
        }
        return level;
    }

    public int maxLevel() {
        return levelThresholds.size();
    }

    /** 下一级所需累计点数；已满级时返回负数。 */
    public double nextThreshold(int currentLevel) {
        if (currentLevel >= levelThresholds.size()) {
            return -1.0;
        }
        return levelThresholds.get(currentLevel);
    }

    /** 当前等级起始所需累计点数（用于进度条显示）。 */
    public double levelFloor(int currentLevel) {
        int index = Math.max(0, Math.min(currentLevel - 1, levelThresholds.size() - 1));
        return levelThresholds.get(index);
    }

    public double pointsForAction(ProficiencyAction action) {
        return actionPoints.getOrDefault(action, 0.0);
    }
}
