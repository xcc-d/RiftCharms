package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

/**
 * 单条主动技能定义，对应 {@code data/<namespace>/active_skills/<id>.json}（design D9.8）。
 *
 * <p>{@code proficiency}/{@code level} 与 {@code required_rift_level} 为解锁条件（专精等级与副本等级同时达标）；
 * {@code cooldown_ticks} 为冷却占位参数。当前阶段主动技能仅完成定义、解锁与装配/预设，实际释放逻辑待后续任务接入。
 */
public record ActiveSkillDefinition(ResourceLocation proficiency, int level, int requiredRiftLevel,
                                    int cooldownTicks) {

    public static final Codec<ActiveSkillDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("proficiency").forGetter(ActiveSkillDefinition::proficiency),
            Codec.intRange(1, 100).fieldOf("level").forGetter(ActiveSkillDefinition::level),
            Codec.intRange(1, 100).optionalFieldOf("required_rift_level", 1)
                    .forGetter(ActiveSkillDefinition::requiredRiftLevel),
            Codec.intRange(0, 72000).fieldOf("cooldown_ticks").forGetter(ActiveSkillDefinition::cooldownTicks)
    ).apply(instance, ActiveSkillDefinition::new));
}
