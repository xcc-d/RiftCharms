package com.xcc.riftcharms.client;

import com.xcc.riftcharms.tag.CharacterInfoNetwork;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.TagLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.TierLine;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * 角色信息面板：顶部页签切换羁绊 / 熟练度 / 技能（roadmap P0-T12）。
 */
public class CharacterInfoScreen extends Screen {

    private enum Tab {
        BONDS("screen.riftcharms.tab.bonds"),
        MASTERY("screen.riftcharms.tab.mastery"),
        SKILLS("screen.riftcharms.tab.skills");

        private final String translationKey;

        Tab(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    private static final int DEFAULT_WIDTH = 360;
    private static final int DEFAULT_HEIGHT = 220;
    private static final int COLOR_PANEL = 0xD0101010;
    private static final int COLOR_BORDER = 0xFF8A8A8A;
    private static final int COLOR_TITLE = 0xFFFFFFFF;
    private static final int COLOR_TEXT = 0xFFE0E0E0;
    private static final int COLOR_MUTED = 0xFF9A9A9A;
    private static final int COLOR_REACHED = 0xFF7CFF7C;

    private Tab activeTab = Tab.BONDS;
    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int tabWidth;
    private int tabY;

    public CharacterInfoScreen() {
        super(Component.translatable("screen.riftcharms.character_info.title"));
    }

    @Override
    protected void init() {
        panelWidth = Math.min(DEFAULT_WIDTH, this.width - 20);
        panelHeight = Math.min(DEFAULT_HEIGHT, this.height - 20);
        panelLeft = (this.width - panelWidth) / 2;
        panelTop = (this.height - panelHeight) / 2;

        tabY = panelTop + 24;
        tabWidth = (panelWidth - 32) / 3;
        int x = panelLeft + 8;
        for (Tab tab : Tab.values()) {
            Button button = Button.builder(Component.translatable(tab.translationKey),
                            ignored -> this.activeTab = tab)
                    .bounds(x, tabY, tabWidth, 20)
                    .build();
            this.addRenderableWidget(button);
            x += tabWidth + 4;
        }
        CharacterInfoNetwork.requestSnapshot();
    }

    public void onSnapshotUpdated() {
        // 下一次帧渲染自动读取最新快照
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int panelKey = CharacterInfoClient.OPEN_PANEL.getKey().getValue();
        int inventoryKey = this.minecraft == null
                ? org.lwjgl.glfw.GLFW.GLFW_KEY_E
                : this.minecraft.options.keyInventory.getKey().getValue();
        if (keyCode == panelKey || keyCode == inventoryKey) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0x80000000);
        graphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, COLOR_PANEL);
        graphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + 1, COLOR_BORDER);
        graphics.fill(panelLeft, panelTop + panelHeight - 1, panelLeft + panelWidth, panelTop + panelHeight, COLOR_BORDER);
        graphics.fill(panelLeft, panelTop, panelLeft + 1, panelTop + panelHeight, COLOR_BORDER);
        graphics.fill(panelLeft + panelWidth - 1, panelTop, panelLeft + panelWidth, panelTop + panelHeight, COLOR_BORDER);

        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, panelTop + 8, COLOR_TITLE);

        // 当前页签高亮下划线
        int activeIndex = activeTab.ordinal();
        int activeX = panelLeft + 8 + activeIndex * (tabWidth + 4);
        graphics.fill(activeX, tabY + 20, activeX + tabWidth, tabY + 22, COLOR_REACHED);

        int contentLeft = panelLeft + 12;
        int contentTop = tabY + 30;
        int contentRight = panelLeft + panelWidth - 12;
        int contentBottom = panelTop + panelHeight - 8;
        switch (activeTab) {
            case BONDS -> renderBonds(graphics, contentLeft, contentTop, contentRight, contentBottom);
            case MASTERY -> renderPlaceholder(graphics,
                    Component.translatable("screen.riftcharms.mastery.placeholder"), contentTop);
            case SKILLS -> renderPlaceholder(graphics,
                    Component.translatable("screen.riftcharms.skills.placeholder"), contentTop);
        }
    }

    private void renderPlaceholder(GuiGraphics graphics, Component message, int y) {
        graphics.drawString(this.font, message, panelLeft + 12, y, COLOR_MUTED);
    }

    private void renderBonds(GuiGraphics graphics, int left, int top, int right, int bottom) {
        CharacterInfoNetwork.Snapshot snapshot = CharacterInfoClientState.snapshot();
        if (snapshot == null) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.loading"),
                    this.width / 2, top + 8, COLOR_MUTED);
            return;
        }
        if (snapshot.tags().isEmpty()) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.bonds.empty"),
                    left, top, COLOR_MUTED);
            return;
        }
        int maxWidth = right - left;
        int y = top;
        for (TagLine tag : snapshot.tags()) {
            if (y + this.font.lineHeight > bottom) {
                break;
            }
            ResourceLocation id = ResourceLocation.tryParse(tag.tagId());
            Component tagName = id == null
                    ? Component.literal(tag.tagId())
                    : Component.translatable("tag." + id.getNamespace() + "." + id.getPath());
            MutableComponent header = Component.literal("")
                    .append(tagName)
                    .append(Component.literal("  "))
                    .append(Component.translatable("screen.riftcharms.bonds.count", tag.count()));
            graphics.drawString(this.font, header, left, y, COLOR_TITLE);
            y += this.font.lineHeight + 2;

            for (TierLine tier : tag.tiers()) {
                if (y + this.font.lineHeight > bottom) {
                    break;
                }
                MutableComponent line = Component.translatable(
                        tier.reached() ? "screen.riftcharms.bonds.tier_reached" : "screen.riftcharms.bonds.tier_locked",
                        tier.threshold());
                List<Component> effects = decodeEffects(tier.effectJson());
                if (!effects.isEmpty()) {
                    line.append(Component.literal("："));
                    for (int i = 0; i < effects.size(); i++) {
                        if (i > 0) {
                            line.append(Component.literal(" / "));
                        }
                        line.append(effects.get(i));
                    }
                }
                List<net.minecraft.util.FormattedCharSequence> wrapped =
                        this.font.split(line, maxWidth);
                int color = tier.reached() ? COLOR_REACHED : COLOR_MUTED;
                for (net.minecraft.util.FormattedCharSequence sequence : wrapped) {
                    if (y + this.font.lineHeight > bottom) {
                        break;
                    }
                    graphics.drawString(this.font, sequence, left + 8, y, color);
                    y += this.font.lineHeight;
                }
            }
            y += 4;
        }
    }

    private static List<Component> decodeEffects(List<String> jsons) {
        List<Component> effects = new ArrayList<>(jsons.size());
        for (String json : jsons) {
            Component component = Component.Serializer.fromJson(json);
            if (component != null) {
                effects.add(component);
            }
        }
        return effects;
    }
}
