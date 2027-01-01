package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.curio.CharmSlots;
import com.xcc.riftcharms.data.TagThresholdTable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/**
 * 标签计数 Tracker：全模组唯一的标签计数入口（design D3.2、conventions C4、roadmap P0-T03）。
 *
 * <ul>
 *   <li>只统计当前已解锁的 {@code rift_charm} 栏位中已装备的饰品（初始 4 个）</li>
 *   <li>同一物品 ID 在多个栏位只计一次</li>
 *   <li>计数只来自物品标签 {@code riftcharms:tag_*}，饰品本身不持有任何属性字段</li>
 *   <li>计数为派生数据，不持久化；登录/装备变化/死亡/维度切换/定时校验时重算</li>
 * </ul>
 */
public final class TagTracker {

    /** 定时校验间隔：1 秒（20 tick）兜底重算一次。 */
    public static final int RECHECK_INTERVAL_TICKS = 20;

    /** 无法从阈值表推导时的最高计数档位（占位，design D3.3）。 */
    public static final int DEFAULT_MAX_TIER = 6;

    private static final Map<UUID, Map<TagKey<Item>, Integer>> COUNTS = new ConcurrentHashMap<>();

    private TagTracker() {
    }

    /**
     * 重算玩家当前所有流派标签计数，若相对上次发生变化则更新缓存并写调试日志。
     *
     * @return 是否发生变化
     */
    public static boolean recalculate(ServerPlayer player) {
        Map<TagKey<Item>, Integer> next = compute(player);
        Map<TagKey<Item>, Integer> previous = COUNTS.put(player.getUUID(), next);
        if (!next.equals(previous)) {
            RiftCharms.LOGGER.debug("Tag counts updated for {}: {}",
                    player.getGameProfile().getName(), describe(next));
            return true;
        }
        return false;
    }

    /** 读取玩家当前标签计数（只读快照；未缓存时先计算）。 */
    public static Map<TagKey<Item>, Integer> getCounts(ServerPlayer player) {
        return COUNTS.computeIfAbsent(player.getUUID(), ignored -> compute(player));
    }

    /** 读取某标签当前计数。 */
    public static int getCount(ServerPlayer player, TagKey<Item> tag) {
        return getCounts(player).getOrDefault(tag, 0);
    }

    /** 仅按已装备饰品计算的原始标签计数（不含共鸣加值）。 */
    public static Map<TagKey<Item>, Integer> getBaseCounts(ServerPlayer player) {
        return computeBase(player);
    }

    /** 某标签允许的最终计数上限：取其阈值表的最高档位，无表时取 {@link #DEFAULT_MAX_TIER}。 */
    public static int maxTier(ResourceLocation tagId) {
        TagThresholdTable table = TagThresholds.tables().get(tagId);
        if (table == null) {
            return DEFAULT_MAX_TIER;
        }
        int max = 0;
        for (int threshold : table.thresholds().keySet()) {
            max = Math.max(max, threshold);
        }
        return max > 0 ? max : DEFAULT_MAX_TIER;
    }

    /** 玩家退出时清理内存缓存。 */
    public static void clear(UUID playerId) {
        COUNTS.remove(playerId);
    }

    /** 供调试命令使用：列出玩家全部已装备饰品的标签计数。 */
    public static String describe(Map<TagKey<Item>, Integer> counts) {
        if (counts.isEmpty()) {
            return "{}";
        }
        StringBuilder sb = new StringBuilder("{");
        counts.entrySet().stream()
                .sorted((a, b) -> a.getKey().location().compareTo(b.getKey().location()))
                .forEach(entry -> {
                    if (sb.length() > 1) {
                        sb.append(", ");
                    }
                    sb.append(entry.getKey().location()).append('=').append(entry.getValue());
                });
        return sb.append('}').toString();
    }

    /** 最终计数 = 饰品实际件数 + 持久化共鸣加值，并夹在 0..该标签最高阈值档。 */
    private static Map<TagKey<Item>, Integer> compute(ServerPlayer player) {
        Map<TagKey<Item>, Integer> base = computeBase(player);
        MinecraftServer server = player.getServer();
        if (server == null) {
            return base;
        }
        Map<ResourceLocation, Integer> bonuses = PlayerProgressData.get(server).getBondBonuses(player.getUUID());
        if (bonuses.isEmpty()) {
            return base;
        }
        Map<TagKey<Item>, Integer> result = new HashMap<>(base);
        bonuses.forEach((tagId, bonus) -> {
            if (bonus == 0) {
                return;
            }
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
            int actual = base.getOrDefault(tagKey, 0);
            int total = Math.max(0, Math.min(maxTier(tagId), actual + bonus));
            if (total > 0) {
                result.put(tagKey, total);
            } else {
                result.remove(tagKey);
            }
        });
        return Map.copyOf(result);
    }

    /** 仅统计已装备饰品的标签件数（同 ID 去重），不含共鸣加值。 */
    private static Map<TagKey<Item>, Integer> computeBase(ServerPlayer player) {
        Optional<ICuriosItemHandler> inventory = CuriosApi.getCuriosInventory(player).resolve();
        if (inventory.isEmpty()) {
            return Map.of();
        }
        Optional<ICurioStacksHandler> handler = inventory.get().getStacksHandler(CharmSlots.RIFT_CHARM);
        if (handler.isEmpty()) {
            return Map.of();
        }

        IDynamicStackHandler stacks = handler.get().getStacks();
        Set<Item> seenItems = new HashSet<>();
        Map<TagKey<Item>, Integer> counts = new HashMap<>();

        for (int i = 0; i < stacks.getSlots(); i++) {
            ItemStack stack = stacks.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }
            // 同一物品 ID 多栏位只计一次
            if (!seenItems.add(stack.getItem())) {
                continue;
            }
            stack.getTags()
                    .filter(TagTracker::isRiftCharmTag)
                    .forEach(tag -> counts.merge(tag, 1, Integer::sum));
        }
        return Map.copyOf(counts);
    }

    /** 是否为共鸣标签（{@code riftcharms:tag_*}）。 */
    public static boolean isRiftCharmTag(TagKey<Item> tag) {
        ResourceLocation id = tag.location();
        return RiftCharms.MODID.equals(id.getNamespace()) && id.getPath().startsWith("tag_");
    }
}
