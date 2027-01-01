package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;
import java.util.List;
import net.minecraft.client.Minecraft;

/** 客户端打开副本相关界面的入口（仅在客户端 Dist 调用）。 */
public final class DungeonClientHooks {

    private DungeonClientHooks() {
    }

    public static void openEntry(String dungeonId, int recommendedLevel, List<String> difficulties) {
        Minecraft.getInstance().setScreen(new DungeonEntryScreen(dungeonId, recommendedLevel, difficulties));
    }

    public static void openLoot(List<DungeonNetwork.LootLine> loot) {
        Minecraft.getInstance().setScreen(new LootResultScreen(loot));
    }
}
