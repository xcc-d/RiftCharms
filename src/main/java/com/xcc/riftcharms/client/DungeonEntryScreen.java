package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** 发起者队伍界面：选择难度、查看邀请状态（准备/拒绝/等待/超时）并决定是否开始。 */
public class DungeonEntryScreen extends Screen {

    private record Hit(int x1, int y1, int x2, int y2, String value) {
    }

    private final String dungeonId;
    private final int recommendedLevel;
    private final List<String> difficulties;
    private final List<Hit> hits = new ArrayList<>();
    private List<DungeonNetwork.MemberLine> members = List.of();
    private int secondsLeft;
    private String difficulty = "normal";
    private boolean suppressCancel;

    public DungeonEntryScreen(String dungeonId, int recommendedLevel, List<String> difficulties,
                              int secondsLeft, List<DungeonNetwork.MemberLine> members) {
        super(Component.translatable("screen.riftcharms.dungeon_entry.title"));
        this.dungeonId = dungeonId;
        this.recommendedLevel = recommendedLevel;
        this.difficulties = difficulties.isEmpty() ? List.of("normal") : difficulties;
        if (!this.difficulties.contains(difficulty)) {
            difficulty = this.difficulties.get(0);
        }
        this.secondsLeft = secondsLeft;
        this.members = members;
    }

    public void updateState(int secondsLeft, List<DungeonNetwork.MemberLine> members) {
        this.secondsLeft = secondsLeft;
        this.members = members;
    }

    @Override
    protected void init() {
        int buttonY = this.height / 2 + 86;
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.dungeon_entry.start"),
                        ignored -> {
                            suppressCancel = true;
                            DungeonNetwork.sendEnter(difficulty);
                            this.onClose();
                        })
                .bounds(this.width / 2 - 110, buttonY, 105, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),
                        ignored -> this.onClose())
                .bounds(this.width / 2 + 5, buttonY, 105, 20).build());
    }

    @Override
    public void onClose() {
        if (!suppressCancel) {
            DungeonNetwork.sendCancelParty();
        }
        super.onClose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        for (Hit hit : hits) {
            if (mouseX >= hit.x1() && mouseX < hit.x2() && mouseY >= hit.y1() && mouseY < hit.y2()) {
                difficulty = hit.value();
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        int left = this.width / 2 - 110;
        int y = this.height / 2 - 98;
        graphics.drawCenteredString(this.font, this.title, this.width / 2, y, 0xFFFFFF);
        y += 18;
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.dungeon_entry.info",
                dungeonId, recommendedLevel), left, y, 0xC0C0C0);
        y += 18;
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.dungeon_entry.difficulty"),
                left, y, 0xFFFFFF);
        y += 12;
        hits.clear();
        int x = left;
        for (String option : difficulties) {
            int w = 66;
            boolean active = option.equals(difficulty);
            graphics.fill(x, y, x + w, y + 18, active ? 0xFF2F5F2F : 0xFF303030);
            graphics.fill(x, y, x + w, y + 1, 0xFF9A9A9A);
            graphics.drawString(this.font, difficultyLabel(option), x + 4, y + 5, 0xFFFFFF);
            hits.add(new Hit(x, y, x + w, y + 18, option));
            x += w + 6;
        }
        y += 28;
        if (members.size() <= 1) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.dungeon_entry.solo"),
                    left, y, 0xFFD070);
        } else {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.dungeon_entry.timer",
                    secondsLeft), left, y, secondsLeft > 0 ? 0xFFD070 : 0x9A9A9A);
        }
        y += 16;
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.dungeon_entry.party",
                members.size()), left, y, 0xFFFFFF);
        y += 14;
        for (DungeonNetwork.MemberLine member : members) {
            Component status = statusLabel(member.status());
            int color = switch (member.status()) {
                case "ready" -> 0x7CFF7C;
                case "leader" -> 0xFFE080;
                case "declined", "expired" -> 0xFF8080;
                default -> 0xB0B0B0;
            };
            graphics.drawString(this.font, Component.literal("[").append(status).append("] ")
                    .append(member.name()), left, y, color);
            y += 14;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static Component difficultyLabel(String id) {
        String key = "difficulty.riftcharms." + id;
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(id);
    }

    private static Component statusLabel(String status) {
        String key = "screen.riftcharms.dungeon_entry.status." + status;
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(status);
    }
}
