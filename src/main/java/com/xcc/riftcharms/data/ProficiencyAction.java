package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Arrays;

/**
 * 熟练度行为动作枚举（design D4.1 / D9.6）：数据文件用字符串权重配置每类行为。
 */
public enum ProficiencyAction {

    /** 近战造成伤害。 */
    MELEE_DAMAGE("melee_damage"),

    /** 低血量时造成伤害。 */
    LOW_HEALTH_DAMAGE("low_health_damage"),

    /** 低血量时击杀。 */
    LOW_HEALTH_KILL("low_health_kill");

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
