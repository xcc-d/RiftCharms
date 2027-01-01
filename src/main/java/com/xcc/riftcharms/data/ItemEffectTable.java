package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;

/**
 * 单个饰品的专属效果表，对应 {@code data/<namespace>/item_effects/<item_id>.json}（design D9.5，roadmap P0-T13）。
 *
 * <p>顶层字段 {@code effects} 为效果数组；效果定义与阈值效果共用 {@link ThresholdEffect}。
 */
public record ItemEffectTable(List<ThresholdEffect> effects) {

    public static final Codec<ItemEffectTable> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ThresholdEffect.CODEC.listOf().fieldOf("effects").forGetter(ItemEffectTable::effects)
    ).apply(instance, ItemEffectTable::new));

    public ItemEffectTable {
        effects = List.copyOf(effects);
    }
}
