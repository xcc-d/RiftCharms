package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;

/** 客户端缓存当前 Boss 范围预警，用于绘制红色半透明地面区域。 */
public final class BossTelegraphClientState {

    public record Active(String type, double x, double y, double z, float dirX, float dirZ,
                         float radius, float length, float angleDegrees, long endMs) {
    }

    private static volatile Active active;

    private BossTelegraphClientState() {
    }

    public static void accept(DungeonNetwork.BossTelegraphMessage message) {
        active = new Active(message.type(), message.x(), message.y(), message.z(), message.dirX(), message.dirZ(),
                message.radius(), message.length(), message.angleDegrees(),
                System.currentTimeMillis() + Math.max(5, message.durationTicks()) * 50L);
    }

    public static Active active() {
        Active current = active;
        if (current == null || System.currentTimeMillis() > current.endMs()) {
            return null;
        }
        return current;
    }
}
