package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Arrays;

/**
 * 6 件档规则改变的枚举（design D9.3，conventions C6：不写 Java 类名）。
 */
public enum RuleType {

    /** 禁止使用盾牌格挡。 */
    DISABLE_SHIELD("disable_shield"),

    /** 受到的伤害乘以倍率（glass_cannon 6 件档占位效果）。 */
    DAMAGE_TAKEN_MULTIPLIER("damage_taken_multiplier");

    public static final Codec<RuleType> CODEC = Codec.STRING.comapFlatMap(
            name -> Arrays.stream(values())
                    .filter(value -> value.jsonName.equals(name))
                    .findFirst()
                    .<DataResult<RuleType>>map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown rule: " + name)),
            value -> value.jsonName);

    private final String jsonName;

    RuleType(String jsonName) {
        this.jsonName = jsonName;
    }
}
