package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 被邀请玩家的准备/拒绝弹窗。 */
public class InvitePromptScreen extends Screen {

    private final String inviterName;
    private final String dungeonId;
    private int secondsLeft;
    private boolean answered;

    public InvitePromptScreen(String inviterName, String dungeonId, int secondsLeft) {
        super(Component.translatable("screen.riftcharms.invite.title"));
        this.inviterName = inviterName;
        this.dungeonId = dungeonId;
        this.secondsLeft = secondsLeft;
    }

    public void updateState(int secondsLeft) {
        this.secondsLeft = secondsLeft;
    }

    @Override
    protected void init() {
        int buttonY = this.height / 2 + 28;
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.invite.ready"),
                        ignored -> {
                            answered = true;
                            DungeonNetwork.sendInviteResponse(true);
                            this.onClose();
                        })
                .bounds(this.width / 2 - 110, buttonY, 105, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.invite.decline"),
                        ignored -> {
                            answered = true;
                            DungeonNetwork.sendInviteResponse(false);
                            this.onClose();
                        })
                .bounds(this.width / 2 + 5, buttonY, 105, 20).build());
    }

    @Override
    public void onClose() {
        if (!answered) {
            answered = true;
            DungeonNetwork.sendInviteResponse(false);
        }
        super.onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        int centerX = this.width / 2;
        int y = this.height / 2 - 44;
        graphics.drawCenteredString(this.font, this.title, centerX, y, 0xFFFFFF);
        y += 20;
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.invite.info",
                inviterName, dungeonId), centerX, y, 0xC0C0C0);
        y += 18;
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.invite.timer",
                secondsLeft), centerX, y, secondsLeft > 0 ? 0xFFD070 : 0xFF8080);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
