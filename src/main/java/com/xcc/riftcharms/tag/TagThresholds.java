package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.data.TagThresholdTable;
import com.xcc.riftcharms.data.ThresholdEffect;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * 阈值效果表注册中心：保存数据包重载后的表，并按玩家当前标签计数计算生效档位（design D9.3，roadmap P0-T04）。
 */
public final class TagThresholds {

    private static volatile Map<ResourceLocation, TagThresholdTable> tables = Map.of();

    private TagThresholds() {
    }

    /** 某个标签某档位下生效的单条效果。 */
    public record ActiveEffect(ResourceLocation tagId, int threshold, int index, ThresholdEffect effect) {

        /** 稳定的效果来源键，用于标识属性修饰符 UUID 与条件状态。 */
        public String sourceKey() {
            return tagId + "#" + threshold + "#" + index;
        }
    }

    /** 数据包重载完成后整体替换表集合。 */
    public static void replace(Map<ResourceLocation, TagThresholdTable> loaded) {
        tables = Map.copyOf(loaded);
    }

    public static Map<ResourceLocation, TagThresholdTable> tables() {
        return tables;
    }

    /** 按玩家当前标签计数，返回所有已达阈值的标签效果。 */
    public static List<ActiveEffect> activeEffects(ServerPlayer player) {
        Map<ResourceLocation, TagThresholdTable> snapshot = tables;
        if (snapshot.isEmpty()) {
            return List.of();
        }
        Map<TagKey<Item>, Integer> counts = TagTracker.getCounts(player);
        List<ActiveEffect> active = new ArrayList<>();
        snapshot.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(tableEntry -> {
                    ResourceLocation tagId = tableEntry.getKey();
                    TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
                    int count = counts.getOrDefault(tagKey, 0);
                    if (count <= 0) {
                        return;
                    }
                    tableEntry.getValue().thresholds().entrySet().stream()
                            .sorted(Comparator.comparingInt(Map.Entry::getKey))
                            .forEach(thresholdEntry -> {
                                if (count < thresholdEntry.getKey()) {
                                    return;
                                }
                                List<ThresholdEffect> effects = thresholdEntry.getValue();
                                for (int i = 0; i < effects.size(); i++) {
                                    active.add(new ActiveEffect(tagId, thresholdEntry.getKey(), i, effects.get(i)));
                                }
                            });
                });
        return active;
    }
}
