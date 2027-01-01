package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Arrays;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * 阈值效果中的属性修饰运算方式（design D9.3，conventions C6）。
 */
public enum AttributeOperation {

    ADDITION("addition", AttributeModifier.Operation.ADDITION),
    MULTIPLY_BASE("multiply_base", AttributeModifier.Operation.MULTIPLY_BASE),
    MULTIPLY_TOTAL("multiply_total", AttributeModifier.Operation.MULTIPLY_TOTAL);

    public static final Codec<AttributeOperation> CODEC = Codec.STRING.comapFlatMap(
            name -> Arrays.stream(values())
                    .filter(value -> value.jsonName.equals(name))
                    .findFirst()
                    .<DataResult<AttributeOperation>>map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown attribute operation: " + name)),
            value -> value.jsonName);

    private final String jsonName;
    private final AttributeModifier.Operation operation;

    AttributeOperation(String jsonName, AttributeModifier.Operation operation) {
        this.jsonName = jsonName;
        this.operation = operation;
    }

    public AttributeModifier.Operation operation() {
        return operation;
    }
}
