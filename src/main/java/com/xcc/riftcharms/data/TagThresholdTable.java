package com.xcc.riftcharms.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Map;

/**
 * 单个标签的阈值效果表，对应 {@code data/<namespace>/tag_thresholds/<tag>.json}（design D9.3）。
 */
public record TagThresholdTable(Map<Integer, java.util.List<ThresholdEffect>> thresholds) {

    private static final Codec<Integer> THRESHOLD_KEY = Codec.STRING.comapFlatMap(
            key -> {
                try {
                    int value = Integer.parseInt(key);
                    if (value <= 0) {
                        return DataResult.error(() -> "Threshold must be positive: " + key);
                    }
                    return DataResult.success(value);
                } catch (NumberFormatException exception) {
                    return DataResult.error(() -> "Threshold key must be a number: " + key);
                }
            },
            Object::toString);

    public static final Codec<TagThresholdTable> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(THRESHOLD_KEY, ThresholdEffect.CODEC.listOf())
                    .fieldOf("thresholds")
                    .forGetter(TagThresholdTable::thresholds)
    ).apply(instance, TagThresholdTable::new));

    public TagThresholdTable {
        thresholds = Map.copyOf(thresholds);
    }
}
