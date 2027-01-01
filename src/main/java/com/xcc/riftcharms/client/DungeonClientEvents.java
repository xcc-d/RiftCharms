package com.xcc.riftcharms.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xcc.riftcharms.RiftCharms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;

/** 世界内渲染 Boss 技能范围（红色半透明填充，类似动作游戏地面预警）。 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class DungeonClientEvents {

    private DungeonClientEvents() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (Minecraft.getInstance().level == null || Minecraft.getInstance().player == null) {
            return;
        }
        BossTelegraphClientState.Active active = BossTelegraphClientState.active();
        if (active == null) {
            return;
        }
        float pulse = (float) (0.34 + 0.10 * Math.sin(System.currentTimeMillis() / 90.0));
        float red = 1.0f;
        float green = 0.08f;
        float blue = 0.08f;
        PoseStack poseStack = event.getPoseStack();
        net.minecraft.client.Camera camera = event.getCamera();
        poseStack.pushPose();
        poseStack.translate(-camera.getPosition().x, -camera.getPosition().y, -camera.getPosition().z);
        Matrix4f matrix = poseStack.last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        String type = active.type().toLowerCase();
        switch (type) {
            case "circle" -> addCircle(buffer, matrix, active, red, green, blue, pulse);
            case "cone" -> addCone(buffer, matrix, active, red, green, blue, pulse);
            case "line" -> addLine(buffer, matrix, active, red, green, blue, pulse);
            default -> {
            }
        }
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        poseStack.popPose();
    }

    private static void addCircle(BufferBuilder buffer, Matrix4f matrix, BossTelegraphClientState.Active active,
                                  float r, float g, float b, float a) {
        int segments = 48;
        double radius = active.radius();
        for (int i = 0; i < segments; i++) {
            double angle1 = Math.PI * 2 * i / segments;
            double angle2 = Math.PI * 2 * (i + 1) / segments;
            vertex(buffer, matrix, active.x(), active.y(), active.z(), r, g, b, a);
            vertex(buffer, matrix, active.x() + Math.cos(angle1) * radius, active.y(),
                    active.z() + Math.sin(angle1) * radius, r, g, b, a);
            vertex(buffer, matrix, active.x() + Math.cos(angle2) * radius, active.y(),
                    active.z() + Math.sin(angle2) * radius, r, g, b, a);
        }
    }

    private static void addCone(BufferBuilder buffer, Matrix4f matrix, BossTelegraphClientState.Active active,
                                float r, float g, float b, float a) {
        int segments = 32;
        double radius = active.radius();
        double baseAngle = Math.atan2(active.dirZ(), active.dirX());
        double half = Math.toRadians(active.angleDegrees() / 2.0);
        for (int i = 0; i < segments; i++) {
            double angle1 = baseAngle - half + (half * 2) * i / segments;
            double angle2 = baseAngle - half + (half * 2) * (i + 1) / segments;
            vertex(buffer, matrix, active.x(), active.y(), active.z(), r, g, b, a);
            vertex(buffer, matrix, active.x() + Math.cos(angle1) * radius, active.y(),
                    active.z() + Math.sin(angle1) * radius, r, g, b, a);
            vertex(buffer, matrix, active.x() + Math.cos(angle2) * radius, active.y(),
                    active.z() + Math.sin(angle2) * radius, r, g, b, a);
        }
    }

    private static void addLine(BufferBuilder buffer, Matrix4f matrix, BossTelegraphClientState.Active active,
                                float r, float g, float b, float a) {
        double dx = active.dirX();
        double dz = active.dirZ();
        double length = active.length();
        double halfWidth = active.radius();
        double px = -dz;
        double pz = dx;
        double x0 = active.x() - px * halfWidth;
        double z0 = active.z() - pz * halfWidth;
        double x1 = active.x() + px * halfWidth;
        double z1 = active.z() + pz * halfWidth;
        double x2 = active.x() + dx * length - px * halfWidth;
        double z2 = active.z() + dz * length - pz * halfWidth;
        double x3 = active.x() + dx * length + px * halfWidth;
        double z3 = active.z() + dz * length + pz * halfWidth;
        vertex(buffer, matrix, x0, active.y(), z0, r, g, b, a);
        vertex(buffer, matrix, x1, active.y(), z1, r, g, b, a);
        vertex(buffer, matrix, x2, active.y(), z2, r, g, b, a);
        vertex(buffer, matrix, x2, active.y(), z2, r, g, b, a);
        vertex(buffer, matrix, x1, active.y(), z1, r, g, b, a);
        vertex(buffer, matrix, x3, active.y(), z3, r, g, b, a);
    }

    private static void vertex(BufferBuilder buffer, Matrix4f matrix, double x, double y, double z,
                               float r, float g, float b, float a) {
        buffer.vertex(matrix, (float) x, (float) y, (float) z).color(r, g, b, a).endVertex();
    }
}
