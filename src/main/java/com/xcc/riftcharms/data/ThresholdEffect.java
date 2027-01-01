package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

/**
 * 单个阈值档位的效果定义（design D9.3，schema 已由人工确认）。
 *
 * <p>JSON 通过 {@code type} 区分 {@code attribute / condition / rule}：
 * <pre>
 * {"type":"attribute","attribute":"minecraft:generic.attack_damage","amount":0.05,"operation":"multiply_base"}
 * {"type":"condition","trigger":"on_damaged","duration_ticks":60,"attribute":"...","amount":0.15,"operation":"multiply_base"}
 * {"type":"rule","rule":"disable_shield"}
 * </pre>
 */
public sealed interface ThresholdEffect
        permits ThresholdEffect.Attribute, ThresholdEffect.Condition, ThresholdEffect.Rule {

    Codec<ThresholdEffect> CODEC = Codec.STRING.dispatch("type", ThresholdEffect::type,
            type -> switch (type) {
                case Attribute.TYPE -> Attribute.CODEC;
                case Condition.TYPE -> Condition.CODEC;
                case Rule.TYPE -> Rule.CODEC;
                default -> throw new IllegalArgumentException("Unknown threshold effect type: " + type);
            });

    String type();

    /** 常驻属性修饰（2 件档）。 */
    record Attribute(ResourceLocation attribute, double amount, AttributeOperation operation)
            implements ThresholdEffect {

        public static final String TYPE = "attribute";
        public static final Codec<Attribute> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("attribute").forGetter(Attribute::attribute),
                Codec.DOUBLE.fieldOf("amount").forGetter(Attribute::amount),
                AttributeOperation.CODEC.fieldOf("operation").forGetter(Attribute::operation)
        ).apply(instance, Attribute::new));

        @Override
        public String type() {
            return TYPE;
        }
    }

    /** 条件触发属性修饰（4 件档）。 */
    record Condition(ConditionTrigger trigger, int durationTicks, ResourceLocation attribute,
                     double amount, AttributeOperation operation) implements ThresholdEffect {

        public static final String TYPE = "condition";
        public static final Codec<Condition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ConditionTrigger.CODEC.fieldOf("trigger").forGetter(Condition::trigger),
                Codec.intRange(1, 72000).fieldOf("duration_ticks").forGetter(Condition::durationTicks),
                ResourceLocation.CODEC.fieldOf("attribute").forGetter(Condition::attribute),
                Codec.DOUBLE.fieldOf("amount").forGetter(Condition::amount),
                AttributeOperation.CODEC.fieldOf("operation").forGetter(Condition::operation)
        ).apply(instance, Condition::new));

        @Override
        public String type() {
            return TYPE;
        }
    }

    /** 规则改变（6 件档）；amount 对无参规则可省略。 */
    record Rule(RuleType rule, double amount) implements ThresholdEffect {

        public static final String TYPE = "rule";
        public static final Codec<Rule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                RuleType.CODEC.fieldOf("rule").forGetter(Rule::rule),
                Codec.DOUBLE.optionalFieldOf("amount", 1.0).forGetter(Rule::amount)
        ).apply(instance, Rule::new));

        @Override
        public String type() {
            return TYPE;
        }
    }
}
