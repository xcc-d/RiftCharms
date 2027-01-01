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
 * 天赋树常驻效果来源：按已点亮节点生成效果，交由
 * {@link com.xcc.riftcharms.tag.ThresholdEffectManager} 统一合并与规则门控。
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
        data.migrateLegacyTalents(player.getUUID());
        List<ActiveEffect> active = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Integer> entry : data.getAllocatedTalents(player.getUUID()).entrySet()) {
            ProgressionCatalog.TalentNodeDef definition = ProgressionCatalog.treeNode(entry.getKey());
            if (definition == null || entry.getValue() <= 0) {
                continue;
            }
            List<ThresholdEffect> effects = definition.effects();
            for (int i = 0; i < effects.size(); i++) {
                active.add(new ActiveEffect("talent:" + entry.getKey() + "-" + i, effects.get(i)));
            }
        }
        return active;
    }
}
