package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.PassiveDefinition;
import com.xcc.riftcharms.data.ThresholdEffect;
import com.xcc.riftcharms.tag.TagTracker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * 被动效果运行时：把玩家已装备且满足解锁/标签件数条件的被动转换为统一效果来源（design D4.3 / D5.2）。
 */
public final class PassiveEffects {

    private PassiveEffects() {
    }

    public record ActiveEffect(ResourceLocation passiveId, int index, ThresholdEffect effect) {

        public String sourceKey() {
            return "passive:" + passiveId + "#" + index;
        }
    }

    public static boolean isUnlocked(ServerPlayer player, PassiveDefinition definition) {
        return ProficiencyManager.getLevel(player, definition.tag()) >= definition.level();
    }

    public static boolean conditionMet(ServerPlayer player, PassiveDefinition definition) {
        if (definition.requiredCount() <= 0) {
            return true;
        }
        TagKey<Item> tagKey = TagKey.create(Registries.ITEM, definition.tag());
        return TagTracker.getCount(player, tagKey) >= definition.requiredCount();
    }

    public static List<ActiveEffect> activeEffects(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return List.of();
        }
        List<ResourceLocation> equipped = PlayerProgressData.get(server)
                .getEquippedPassives(player.getUUID());
        if (equipped.isEmpty()) {
            return List.of();
        }
        List<ActiveEffect> active = new ArrayList<>();
        for (ResourceLocation passiveId : equipped) {
            PassiveDefinition definition = PassiveCatalog.get(passiveId);
            if (definition == null || !isUnlocked(player, definition) || !conditionMet(player, definition)) {
                continue;
            }
            List<ThresholdEffect> effects = definition.effects();
            for (int i = 0; i < effects.size(); i++) {
                active.add(new ActiveEffect(passiveId, i, effects.get(i)));
            }
        }
        return active;
    }
}
