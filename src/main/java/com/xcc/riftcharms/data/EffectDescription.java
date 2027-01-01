package com.xcc.riftcharms.data;

import java.math.BigDecimal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;

/**
 * 通用效果文本描述（design D9.3 / D9.5）：服务端生成可翻译 {@link Component}，
 * 供角色信息面板与物品提示（tooltip）共用。
 */
public final class EffectDescription {

    private EffectDescription() {
    }

    public static Component describe(ThresholdEffect effect) {
        if (effect instanceof ThresholdEffect.Attribute attribute) {
            return Component.translatable("screen.riftcharms.effect.attribute",
                    attributeName(attribute.attribute()),
                    formatModifier(attribute.amount(), attribute.operation()));
        }
        if (effect instanceof ThresholdEffect.Condition condition) {
            return Component.translatable("screen.riftcharms.effect.on_damaged",
                    attributeName(condition.attribute()),
                    formatModifier(condition.amount(), condition.operation()),
                    plainNumber(condition.durationTicks() / 20.0));
        }
        if (effect instanceof ThresholdEffect.Rule rule) {
            if (rule.rule() == RuleType.DISABLE_SHIELD) {
                return Component.translatable("screen.riftcharms.effect.disable_shield");
            }
            if (rule.rule() == RuleType.DAMAGE_TAKEN_MULTIPLIER) {
                return Component.translatable("screen.riftcharms.effect.damage_taken_multiplier",
                        plainNumber(rule.amount()));
            }
        }
        return Component.literal(effect.toString());
    }

    private static Component attributeName(ResourceLocation attributeId) {
        Attribute attribute = BuiltInRegistries.ATTRIBUTE.get(attributeId);
        return attribute == null
                ? Component.literal(attributeId.toString())
                : Component.translatable(attribute.getDescriptionId());
    }

    private static String formatModifier(double amount, AttributeOperation operation) {
        if (operation == AttributeOperation.ADDITION) {
            return signedNumber(amount);
        }
        return signedNumber(amount * 100.0) + "%";
    }

    private static String signedNumber(double value) {
        String text = plainNumber(value);
        return value >= 0 ? "+" + text : text;
    }

    private static String plainNumber(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
