package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** 客户端打开副本相关界面的入口（仅在客户端 Dist 调用）。 */
public final class DungeonClientHooks {

    private DungeonClientHooks() {
    }

    public static void openPartyLobby(String dungeonId, int recommendedLevel, List<String> difficulties,
                                      int secondsLeft, List<DungeonNetwork.MemberLine> members) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof DungeonEntryScreen screen && screen != null) {
            screen.updateState(secondsLeft, members);
            return;
        }
        minecraft.setScreen(new DungeonEntryScreen(dungeonId, recommendedLevel, difficulties, secondsLeft, members));
    }

    public static void handleInvitePrompt(String inviterName, String dungeonId, int secondsLeft, String status) {
        Minecraft minecraft = Minecraft.getInstance();
        if ("pending".equals(status)) {
            if (minecraft.screen instanceof InvitePromptScreen screen) {
                screen.updateState(secondsLeft);
            } else {
                minecraft.setScreen(new InvitePromptScreen(inviterName, dungeonId, secondsLeft));
            }
            return;
        }
        if (minecraft.screen instanceof InvitePromptScreen) {
            minecraft.setScreen(null);
        }
        LocalPlayer player = minecraft.player;
        if (player != null) {
            String key = "message.riftcharms.dungeon.invite_" + status;
            player.displayClientMessage(Component.translatable(key), true);
        }
    }

    public static void openBranchTrial() {
        Minecraft.getInstance().setScreen(new BranchTrialScreen());
    }

    public static void openLoot(List<DungeonNetwork.LootLine> loot) {
        Minecraft.getInstance().setScreen(new LootResultScreen(loot));
    }

    public static void openDeathSettlement(int exp, int deaths, int penaltyPercent) {
        Minecraft.getInstance().setScreen(new DungeonDeathScreen(exp, deaths, penaltyPercent));
    }
}
