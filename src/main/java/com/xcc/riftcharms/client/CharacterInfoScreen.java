package com.xcc.riftcharms.client;

import com.xcc.riftcharms.tag.CharacterInfoNetwork;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.MasteryLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.PassiveLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.TagLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.TierLine;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * 角色信息面板：顶部页签切换羁绊 / 熟练度 / 技能（roadmap P0-T12 / P0-T06 / P0-T07）。
 *
 * <p>熟练度页展示各流派熟练度等级与被动列表；点击已解锁被动行即可切换装配状态。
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

    private record PassiveHit(int x1, int y1, int x2, int y2, PassiveLine line) {
    }

    private static final int DEFAULT_WIDTH = 420;
    private static final int DEFAULT_HEIGHT = 280;
    private static final int COLOR_PANEL = 0xD0101010;
    private static final int COLOR_BORDER = 0xFF8A8A8A;
    private static final int COLOR_TITLE = 0xFFFFFFFF;
    private static final int COLOR_TEXT = 0xFFE0E0E0;
    private static final int COLOR_MUTED = 0xFF9A9A9A;
    private static final int COLOR_REACHED = 0xFF7CFF7C;
    private static final int COLOR_WARN = 0xFFFFD37A;
    private static final int COLOR_ROW_HOVER = 0x40FFFFFF;

    private Tab activeTab = Tab.BONDS;
    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int tabWidth;
    private int tabY;
    private final List<PassiveHit> passiveHits = new ArrayList<>();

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
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && activeTab == Tab.MASTERY) {
            for (PassiveHit hit : passiveHits) {
                if (mouseX >= hit.x1() && mouseX <= hit.x2()
                        && mouseY >= hit.y1() && mouseY <= hit.y2()) {
                    if (hit.line().unlocked()) {
                        ResourceLocation id = ResourceLocation.tryParse(hit.line().id());
                        if (id != null) {
                            CharacterInfoNetwork.togglePassive(id);
                        }
                    }
                    return true;
                }
            }
        }
        return false;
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
            case MASTERY -> renderMastery(graphics, contentLeft, contentTop, contentRight, contentBottom,
                    mouseX, mouseY);
            case SKILLS -> renderPlaceholder(graphics,
                    Component.translatable("screen.riftcharms.skills.placeholder"), contentTop);
        }
    }

    private void renderPlaceholder(GuiGraphics graphics, Component message, int y) {
        graphics.drawString(this.font, message, panelLeft + 12, y, COLOR_MUTED);
    }

    private void renderMastery(GuiGraphics graphics, int left, int top, int right, int bottom,
                               int mouseX, int mouseY) {
        passiveHits.clear();
        CharacterInfoNetwork.Snapshot snapshot = CharacterInfoClientState.snapshot();
        if (snapshot == null) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.loading"),
                    this.width / 2, top + 8, COLOR_MUTED);
            return;
        }
        int y = top;
        for (MasteryLine mastery : snapshot.masteries()) {
            if (y + this.font.lineHeight > bottom) {
                return;
            }
            ResourceLocation id = ResourceLocation.tryParse(mastery.tagId());
            Component schoolName = id == null
                    ? Component.literal(mastery.tagId())
                    : Component.translatable("tag." + id.getNamespace() + "." + id.getPath());
            MutableComponent line = Component.literal("")
                    .append(schoolName)
                    .append(Component.literal("  Lv." + mastery.level() + "/" + mastery.maxLevel()))
                    .append(Component.literal("  熟练度 " + plainNumber(mastery.points())));
            if (mastery.nextThreshold() >= 0) {
                line.append(Component.literal("/" + plainNumber(mastery.nextThreshold())));
            } else {
                line.append(Component.translatable("screen.riftcharms.mastery.max_level"));
            }
            graphics.drawString(this.font, line, left, y, COLOR_TITLE);
            y += this.font.lineHeight + 2;
        }

        if (y + this.font.lineHeight > bottom) {
            return;
        }
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.mastery.passive_slots",
                snapshot.passiveSlotsUsed(), snapshot.passiveSlotsLimit()), left, y, COLOR_TITLE);
        y += this.font.lineHeight + 3;

        if (snapshot.passives().isEmpty()) {
            if (y + this.font.lineHeight <= bottom) {
                graphics.drawString(this.font, Component.translatable("screen.riftcharms.mastery.passives_empty"),
                        left, y, COLOR_MUTED);
            }
            return;
        }

        int rowHeight = 22;
        int maxWidth = right - left;
        for (PassiveLine passive : snapshot.passives()) {
            if (y + rowHeight > bottom) {
                break;
            }
            boolean hovered = mouseX >= left && mouseX <= right && mouseY >= y && mouseY < y + rowHeight;
            if (hovered) {
                graphics.fill(left, y, right, y + rowHeight, COLOR_ROW_HOVER);
            }
            ResourceLocation id = ResourceLocation.tryParse(passive.id());
            Component passiveName = id == null
                    ? Component.literal(passive.id())
                    : Component.translatable("passive." + id.getNamespace() + "." + id.getPath());
            Component status = Component.translatable(statusKey(passive));
            int statusColor = statusColor(passive);
            MutableComponent header = Component.literal("")
                    .append(passiveName)
                    .append(Component.literal("  Lv." + passive.level()));
            graphics.drawString(this.font, header, left + 4, y + 2, passive.unlocked() ? COLOR_TEXT : COLOR_MUTED);
            graphics.drawString(this.font, status, right - this.font.width(status) - 4, y + 2, statusColor);

            List<Component> effects = decodeEffects(passive.effectJson());
            if (!effects.isEmpty()) {
                MutableComponent effectLine = Component.literal("");
                for (int i = 0; i < effects.size(); i++) {
                    if (i > 0) {
                        effectLine.append(Component.literal(" / "));
                    }
                    effectLine.append(effects.get(i));
                }
                String text = this.font.plainSubstrByWidth(effectLine.getString(), maxWidth - 16);
                graphics.drawString(this.font, text, left + 12, y + 12, COLOR_MUTED);
            }
            passiveHits.add(new PassiveHit(left, y, right, y + rowHeight, passive));
            y += rowHeight;
        }
        if (y + this.font.lineHeight <= bottom) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.mastery.hint"),
                    left, y + 1, COLOR_MUTED);
        }
    }

    private static String statusKey(PassiveLine passive) {
        if (!passive.unlocked()) {
            return "screen.riftcharms.mastery.status.locked";
        }
        if (passive.active()) {
            return "screen.riftcharms.mastery.status.equipped_active";
        }
        if (passive.equipped()) {
            return "screen.riftcharms.mastery.status.equipped_inactive";
        }
        return "screen.riftcharms.mastery.status.available";
    }

    private static int statusColor(PassiveLine passive) {
        if (!passive.unlocked()) {
            return COLOR_MUTED;
        }
        if (passive.active()) {
            return COLOR_REACHED;
        }
        if (passive.equipped()) {
            return COLOR_WARN;
        }
        return COLOR_TEXT;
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

    private static String plainNumber(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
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
