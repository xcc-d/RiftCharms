package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 地牢失败/团灭结算界面：显示本次副本经验结算，点击按钮后才退出副本。 */
public class DungeonDeathScreen extends Screen {

    private final int exp;
    private final int deaths;
    private final int penaltyPercent;
    private boolean exiting;

    public DungeonDeathScreen(int exp, int deaths, int penaltyPercent) {
        super(Component.translatable("screen.riftcharms.death.title"));
        this.exp = exp;
        this.deaths = deaths;
        this.penaltyPercent = penaltyPercent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int buttonY = this.height / 2 + 62;
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.death.exit"),
                        ignored -> exitDungeon())
                .bounds(centerX - 60, buttonY, 120, 20).build());
    }

    private void exitDungeon() {
        if (exiting) {
            return;
        }
        exiting = true;
        DungeonNetwork.sendDeathExit();
        this.onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 必须通过界面按钮退出，避免误按 Esc 跳过结算说明
        if (keyCode == 256) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int panelWidth = 320;
        int panelHeight = 190;
        int left = centerX - panelWidth / 2;
        int top = centerY - 92;
        int right = left + panelWidth;
        int bottom = top + panelHeight;
        graphics.fill(left, top, right, bottom, 0xE6101018);
        graphics.fill(left, top, right, top + 1, 0xFF6E6E86);
        graphics.fill(left, bottom - 1, right, bottom, 0xFF6E6E86);
        graphics.fill(left, top, left + 1, bottom, 0xFF6E6E86);
        graphics.fill(right - 1, top, right, bottom, 0xFF6E6E86);

        graphics.drawCenteredString(this.font, this.title, centerX, top + 12, 0xFF8080);
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.death.hint"),
                centerX, top + 34, 0xD0D0D0);
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.death.exp_title"),
                centerX, top + 60, 0xAAAAAA);
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.death.exp", exp),
                centerX, top + 82, 0xFFD966);
        graphics.drawCenteredString(this.font,
                Component.translatable("screen.riftcharms.death.deaths", deaths, penaltyPercent),
                centerX, top + 104, 0xFF9C9C);
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.death.penalty_hint"),
                centerX, top + 130, 0xAAAAAA);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
