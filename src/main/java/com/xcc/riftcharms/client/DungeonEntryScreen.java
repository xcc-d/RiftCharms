package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonManager;
import com.xcc.riftcharms.dungeon.DungeonNetwork;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.client.resources.language.I18n;

/** 裂隙钥匙入场界面：选择难度与附近玩家（16 格内，最多 4 人）。 */
public class DungeonEntryScreen extends Screen {

    private record Hit(int x1, int y1, int x2, int y2, String value, boolean difficulty) {
    }

    private final String dungeonId;
    private final int recommendedLevel;
    private final List<String> difficulties;
    private final List<AbstractClientPlayer> nearby = new ArrayList<>();
    private final Set<UUID> selected = new LinkedHashSet<>();
    private final List<Hit> hits = new ArrayList<>();
    private String difficulty = "normal";

    public DungeonEntryScreen(String dungeonId, int recommendedLevel, List<String> difficulties) {
        super(Component.translatable("screen.riftcharms.dungeon_entry.title"));
        this.dungeonId = dungeonId;
        this.recommendedLevel = recommendedLevel;
        this.difficulties = difficulties.isEmpty() ? List.of("normal") : difficulties;
        if (!this.difficulties.contains(difficulty)) {
            difficulty = this.difficulties.get(0);
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.level != null) {
            for (AbstractClientPlayer player : minecraft.level.players()) {
                if (player == minecraft.player) {
                    continue;
                }
                if (player.distanceToSqr(minecraft.player) <= DungeonManager.PARTY_RADIUS * DungeonManager.PARTY_RADIUS
                        && nearby.size() < DungeonManager.MAX_PARTY_SIZE - 1) {
                    nearby.add(player);
                    selected.add(player.getUUID());
                }
            }
        }
    }

    @Override
    protected void init() {
        int buttonY = this.height / 2 + 76;
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.dungeon_entry.start"),
                        ignored -> {
                            DungeonNetwork.sendEnter(difficulty, new ArrayList<>(selected));
                            this.onClose();
                        })
                .bounds(this.width / 2 - 110, buttonY, 105, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),
                        ignored -> this.onClose())
                .bounds(this.width / 2 + 5, buttonY, 105, 20).build());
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
                if (hit.difficulty()) {
                    difficulty = hit.value();
                } else {
                    UUID id = UUID.fromString(hit.value());
                    if (!selected.remove(id)) {
                        if (selected.size() < DungeonManager.MAX_PARTY_SIZE - 1) {
                            selected.add(id);
                        }
                    }
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        int left = this.width / 2 - 110;
        int y = this.height / 2 - 88;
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
            hits.add(new Hit(x, y, x + w, y + 18, option, true));
            x += w + 6;
        }
        y += 28;
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.dungeon_entry.nearby",
                nearby.size() + 1, DungeonManager.MAX_PARTY_SIZE), left, y, 0xFFFFFF);
        y += 14;
        if (nearby.isEmpty()) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.dungeon_entry.no_nearby"),
                    left, y, 0x9A9A9A);
        } else {
            for (AbstractClientPlayer player : nearby) {
                boolean on = selected.contains(player.getUUID());
                graphics.drawString(this.font, (on ? "[✔] " : "[  ] ") + player.getDisplayName().getString(),
                        left, y, on ? 0x7CFF7C : 0xB0B0B0);
                hits.add(new Hit(left, y - 2, left + 200, y + 10, player.getUUID().toString(), false));
                y += 14;
            }
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static Component difficultyLabel(String id) {
        String key = "difficulty.riftcharms." + id;
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(id);
    }
}
