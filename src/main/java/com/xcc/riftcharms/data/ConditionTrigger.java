package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Arrays;

/**
 * 条件效果的触发类型（design D9.3，roadmap P0-T04）。
 */
public enum ConditionTrigger {

    /** 玩家受到伤害后触发限时属性修饰。 */
    ON_DAMAGED("on_damaged");

    public static final Codec<ConditionTrigger> CODEC = Codec.STRING.comapFlatMap(
            name -> Arrays.stream(values())
                    .filter(value -> value.jsonName.equals(name))
                    .findFirst()
                    .<DataResult<ConditionTrigger>>map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown condition trigger: " + name)),
            value -> value.jsonName);

    private final String jsonName;

    ConditionTrigger(String jsonName) {
        this.jsonName = jsonName;
    }
}
