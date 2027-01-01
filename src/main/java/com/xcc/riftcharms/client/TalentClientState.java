package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.TalentNetwork;
import net.minecraft.client.Minecraft;

/** 客户端等级与天赋快照缓存。 */
public final class TalentClientState {

    private static volatile TalentNetwork.Snapshot snapshot;

    private TalentClientState() {
    }

    public static void accept(TalentNetwork.Snapshot newSnapshot) {
        snapshot = newSnapshot;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CharacterInfoScreen screen) {
            screen.onTalentSnapshotUpdated();
        }
    }

    public static TalentNetwork.Snapshot snapshot() {
        return snapshot;
    }
}
