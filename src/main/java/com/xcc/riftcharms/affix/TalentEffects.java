package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.ThresholdEffect;
import com.xcc.riftcharms.dungeon.ProgressionCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 天赋与里程碑常驻效果来源：按已分配天赋等级与已选里程碑生成效果，
 * 交由 {@link com.xcc.riftcharms.tag.ThresholdEffectManager} 统一合并与规则门控。
 */
public final class TalentEffects {

    private TalentEffects() {
    }

    public record ActiveEffect(String sourceKey, ThresholdEffect effect) {
    }

    public static List<ActiveEffect> activeEffects(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return List.of();
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        List<ActiveEffect> active = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Integer> entry : data.getAllocatedTalents(player.getUUID()).entrySet()) {
            ProgressionCatalog.TalentDef definition = ProgressionCatalog.talent(entry.getKey());
            if (definition == null) {
                continue;
            }
            int rank = Math.max(0, Math.min(definition.maxRank(), entry.getValue()));
            for (int r = 0; r < rank; r++) {
                List<ThresholdEffect> effects = definition.effects();
                for (int i = 0; i < effects.size(); i++) {
                    active.add(new ActiveEffect("talent:" + entry.getKey() + "#" + r + "-" + i, effects.get(i)));
                }
            }
        }
        for (Map.Entry<Integer, ResourceLocation> entry : data.getMilestoneChoices(player.getUUID()).entrySet()) {
            ProgressionCatalog.MilestoneDef milestone = ProgressionCatalog.milestone(entry.getKey());
            if (milestone == null) {
                continue;
            }
            for (ProgressionCatalog.MilestoneOption option : milestone.options()) {
                if (!option.id().equals(entry.getValue())) {
                    continue;
                }
                for (int i = 0; i < option.effects().size(); i++) {
                    active.add(new ActiveEffect("milestone:" + entry.getKey() + "-" + i, option.effects().get(i)));
                }
            }
        }
        return active;
    }
}
