package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * 单条被动定义，对应 {@code data/<namespace>/passives/<id>.json}（design D9.7）。
 *
 * <p>{@code proficiency}/{@code level} 为专精解锁条件，{@code required_rift_level} 为副本等级门槛
 * （两者同时达标才解锁）；{@code level} 同时作为「同一熟练度等级全局最多生效 1 个」的互斥档位；
 * {@code effects} 复用 {@link ThresholdEffect}。
 */
public record PassiveDefinition(ResourceLocation proficiency, int level, int requiredRiftLevel,
                                List<ThresholdEffect> effects) {

    public static final Codec<PassiveDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("proficiency").forGetter(PassiveDefinition::proficiency),
            Codec.intRange(1, 100).fieldOf("level").forGetter(PassiveDefinition::level),
            Codec.intRange(1, 100).optionalFieldOf("required_rift_level", 1)
                    .forGetter(PassiveDefinition::requiredRiftLevel),
            ThresholdEffect.CODEC.listOf().fieldOf("effects").forGetter(PassiveDefinition::effects)
    ).apply(instance, PassiveDefinition::new));

    public PassiveDefinition {
        effects = List.copyOf(effects);
    }
}
