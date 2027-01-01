package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Arrays;

/**
 * 熟练度行为动作枚举（design D4.1 / D9.6）：数据文件用字符串权重配置每类行为。
 */
public enum ProficiencyAction {

    /** 奔跑移动距离（按格计）。 */
    SPRINT_DISTANCE("sprint_distance"),

    /** 普通行走距离（按格计）。 */
    WALK_DISTANCE("walk_distance"),

    /** 近战对生物造成伤害。 */
    MELEE_DAMAGE("melee_damage"),

    /** 击杀生物。 */
    MOB_KILL("mob_kill"),

    /** 受到伤害。 */
    DAMAGE_TAKEN("damage_taken"),

    /** 进食一次。 */
    EAT_FOOD("eat_food"),

    /** 挖掘方块（手持镐）。 */
    MINE_BLOCK("mine_block"),

    /** 收获成熟作物。 */
    HARVEST_CROP("harvest_crop"),

    /** 放置方块。 */
    PLACE_BLOCK("place_block");

    public static final Codec<ProficiencyAction> CODEC = Codec.STRING.comapFlatMap(
            name -> Arrays.stream(values())
                    .filter(value -> value.jsonName.equals(name))
                    .findFirst()
                    .<DataResult<ProficiencyAction>>map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown proficiency action: " + name)),
            value -> value.jsonName);

    private final String jsonName;

    ProficiencyAction(String jsonName) {
        this.jsonName = jsonName;
    }
}
