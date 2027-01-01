package com.xcc.riftcharms.client;

import com.xcc.riftcharms.tag.CharacterInfoNetwork;
import net.minecraft.client.Minecraft;

/**
 * 客户端角色信息快照缓存（roadmap P0-T12）。
 */
public final class CharacterInfoClientState {

    private static volatile CharacterInfoNetwork.Snapshot snapshot;

    private CharacterInfoClientState() {
    }

    public static void accept(CharacterInfoNetwork.Snapshot newSnapshot) {
        snapshot = newSnapshot;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CharacterInfoScreen screen) {
            screen.onSnapshotUpdated();
        }
    }

    public static CharacterInfoNetwork.Snapshot snapshot() {
        return snapshot;
    }
}
