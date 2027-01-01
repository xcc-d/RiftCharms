package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * 单条被动定义，对应 {@code data/<namespace>/passives/<id>.json}（design D9.7）。
 *
 * <p>{@code tag} 指定所属流派标签；{@code level} 同时作为解锁所需熟练度等级与
 * 「同一熟练度等级全局最多生效 1 个」的互斥档位；{@code required_count} 为生效所需的
 * 当前标签件数门槛（0 表示不要求）；{@code effects} 复用 {@link ThresholdEffect}。
 */
public record PassiveDefinition(ResourceLocation tag, int level, int requiredCount,
                                List<ThresholdEffect> effects) {

    public static final Codec<PassiveDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("tag").forGetter(PassiveDefinition::tag),
            Codec.intRange(1, 100).fieldOf("level").forGetter(PassiveDefinition::level),
            Codec.intRange(0, 100).optionalFieldOf("required_count", 0)
                    .forGetter(PassiveDefinition::requiredCount),
            ThresholdEffect.CODEC.listOf().fieldOf("effects").forGetter(PassiveDefinition::effects)
    ).apply(instance, PassiveDefinition::new));

    public PassiveDefinition {
        effects = List.copyOf(effects);
    }
}
