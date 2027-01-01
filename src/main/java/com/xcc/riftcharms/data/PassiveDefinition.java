package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * 单条被动定义，对应 {@code data/<namespace>/passives/<id>.json}（design D9.7）。
 *
 * <p>{@code proficiency} 指定解锁所需的熟练度进度条 ID；{@code level} 同时作为解锁所需等级与
 * 「同一熟练度等级全局最多生效 1 个」的互斥档位；{@code effects} 复用 {@link ThresholdEffect}。
 */
public record PassiveDefinition(ResourceLocation proficiency, int level, List<ThresholdEffect> effects) {

    public static final Codec<PassiveDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("proficiency").forGetter(PassiveDefinition::proficiency),
            Codec.intRange(1, 100).fieldOf("level").forGetter(PassiveDefinition::level),
            ThresholdEffect.CODEC.listOf().fieldOf("effects").forGetter(PassiveDefinition::effects)
    ).apply(instance, PassiveDefinition::new));

    public PassiveDefinition {
        effects = List.copyOf(effects);
    }
}
