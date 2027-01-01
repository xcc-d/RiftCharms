package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 分支试炼选择界面：展示正面/负面效果，由玩家确认接受或放弃。 */
public class BranchTrialScreen extends Screen {

    private boolean answered;

    public BranchTrialScreen() {
        super(Component.translatable("screen.riftcharms.branch_trial.title"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int buttonY = this.height / 2 + 36;
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.branch_trial.accept"),
                        ignored -> {
                            answered = true;
                            DungeonNetwork.sendBranchTrialResponse(true);
                            this.onClose();
                        })
                .bounds(this.width / 2 - 110, buttonY, 105, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.branch_trial.decline"),
                        ignored -> {
                            answered = true;
                            DungeonNetwork.sendBranchTrialResponse(false);
                            this.onClose();
                        })
                .bounds(this.width / 2 + 5, buttonY, 105, 20).build());
    }

    @Override
    public void onClose() {
        if (!answered) {
            answered = true;
            DungeonNetwork.sendBranchTrialResponse(false);
        }
        super.onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        int centerX = this.width / 2;
        int y = this.height / 2 - 52;
        graphics.drawCenteredString(this.font, this.title, centerX, y, 0xFFFFFF);
        y += 26;
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.branch_trial.positive"),
                centerX, y, 0x7CFF7C);
        y += 20;
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.branch_trial.negative"),
                centerX, y, 0xFF8080);
        y += 20;
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.branch_trial.hint"),
                centerX, y, 0xB0B0B0);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
