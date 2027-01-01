package com.xcc.riftcharms.client;

import com.xcc.riftcharms.tag.CharacterInfoNetwork;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.ActiveSkillLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.MasteryLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.PassiveLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.PresetLine;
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
 * <p>熟练度页只展示各行为进度条的等级与进度；技能页左侧 2/3 为技能列表与解锁状态，
 * 右侧 1/3 为被动/主动技能栏与预设，支持点击或拖拽装配，点击右侧已装配技能卸下。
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

    private record SkillHit(int x1, int y1, int x2, int y2, boolean passive, String id,
                            boolean unlocked, boolean equipped) {
    }

    private record SlotHit(int x1, int y1, int x2, int y2, boolean passive, String id) {
    }

    private record PresetHit(int x1, int y1, int x2, int y2, int slot, boolean save) {
    }

    private static final int DEFAULT_WIDTH = 480;
    private static final int DEFAULT_HEIGHT = 300;
    private static final int COLOR_PANEL = 0xD0101010;
    private static final int COLOR_BORDER = 0xFF8A8A8A;
    private static final int COLOR_TITLE = 0xFFFFFFFF;
    private static final int COLOR_TEXT = 0xFFE0E0E0;
    private static final int COLOR_MUTED = 0xFF9A9A9A;
    private static final int COLOR_REACHED = 0xFF7CFF7C;
    private static final int COLOR_WARN = 0xFFFFD37A;
    private static final int COLOR_ROW_HOVER = 0x40FFFFFF;
    private static final int COLOR_BAR_BG = 0xFF333333;

    private Tab activeTab = Tab.BONDS;
    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int tabWidth;
    private int tabY;

    private int skillsPanelLeft;
    private int skillsPanelTop;
    private int skillsPanelRight;
    private int skillsPanelBottom;
    private final List<SkillHit> skillHits = new ArrayList<>();
    private final List<SlotHit> slotHits = new ArrayList<>();
    private final List<PresetHit> presetHits = new ArrayList<>();
    private SkillHit draggingSkill;
    private double dragStartX;
    private double dragStartY;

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
        if (button != 0 || activeTab != Tab.SKILLS) {
            return false;
        }
        for (PresetHit hit : presetHits) {
            if (inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                if (hit.save()) {
                    CharacterInfoNetwork.savePreset(hit.slot());
                } else {
                    CharacterInfoNetwork.loadPreset(hit.slot());
                }
                return true;
            }
        }
        for (SlotHit hit : slotHits) {
            if (inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                if (hit.id() != null) {
                    ResourceLocation id = ResourceLocation.tryParse(hit.id());
                    if (id != null) {
                        if (hit.passive()) {
                            CharacterInfoNetwork.togglePassive(id);
                        } else {
                            CharacterInfoNetwork.toggleActive(id);
                        }
                    }
                }
                return true;
            }
        }
        for (SkillHit hit : skillHits) {
            if (inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                draggingSkill = hit;
                dragStartX = mouseX;
                dragStartY = mouseY;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingSkill != null) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingSkill != null) {
            SkillHit skill = draggingSkill;
            draggingSkill = null;
            boolean moved = Math.hypot(mouseX - dragStartX, mouseY - dragStartY) > 4.0;
            boolean overPanel = inside(mouseX, mouseY, skillsPanelLeft, skillsPanelTop,
                    skillsPanelRight, skillsPanelBottom);
            if (skill.unlocked() && (!moved || overPanel)) {
                ResourceLocation id = ResourceLocation.tryParse(skill.id());
                if (id != null) {
                    if (skill.passive()) {
                        CharacterInfoNetwork.togglePassive(id);
                    } else {
                        CharacterInfoNetwork.toggleActive(id);
                    }
                }
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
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

        int activeIndex = activeTab.ordinal();
        int activeX = panelLeft + 8 + activeIndex * (tabWidth + 4);
        graphics.fill(activeX, tabY + 20, activeX + tabWidth, tabY + 22, COLOR_REACHED);

        int contentLeft = panelLeft + 12;
        int contentTop = tabY + 30;
        int contentRight = panelLeft + panelWidth - 12;
        int contentBottom = panelTop + panelHeight - 8;
        switch (activeTab) {
            case BONDS -> renderBonds(graphics, contentLeft, contentTop, contentRight, contentBottom);
            case MASTERY -> renderMastery(graphics, contentLeft, contentTop, contentRight, contentBottom);
            case SKILLS -> renderSkills(graphics, contentLeft, contentTop, contentRight, contentBottom,
                    mouseX, mouseY);
        }
    }

    private void renderMastery(GuiGraphics graphics, int left, int top, int right, int bottom) {
        CharacterInfoNetwork.Snapshot snapshot = CharacterInfoClientState.snapshot();
        if (snapshot == null) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.loading"),
                    this.width / 2, top + 8, COLOR_MUTED);
            return;
        }
        if (snapshot.masteries().isEmpty()) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.mastery.empty"),
                    left, top, COLOR_MUTED);
            return;
        }
        int maxWidth = right - left;
        int y = top;
        for (MasteryLine mastery : snapshot.masteries()) {
            if (y + this.font.lineHeight + 7 > bottom) {
                return;
            }
            ResourceLocation id = ResourceLocation.tryParse(mastery.trackId());
            Component trackName = id == null
                    ? Component.literal(mastery.trackId())
                    : Component.translatable("proficiency." + id.getNamespace() + "." + id.getPath());
            MutableComponent line = Component.literal("")
                    .append(trackName)
                    .append(Component.literal("  Lv." + mastery.level() + "/" + mastery.maxLevel()))
                    .append(Component.literal("  " + plainNumber(mastery.points())));
            if (mastery.nextThreshold() >= 0) {
                line.append(Component.literal("/" + plainNumber(mastery.nextThreshold())));
            } else {
                line.append(Component.translatable("screen.riftcharms.mastery.max_level"));
            }
            graphics.drawString(this.font, line, left, y, COLOR_TITLE);
            y += this.font.lineHeight + 1;

            int barX = left + 8;
            int barWidth = maxWidth - 16;
            int barHeight = 5;
            graphics.fill(barX, y, barX + barWidth, y + barHeight, COLOR_BAR_BG);
            double fraction;
            if (mastery.nextThreshold() < 0) {
                fraction = 1.0;
            } else {
                double span = mastery.nextThreshold() - mastery.levelFloor();
                fraction = span <= 0.0 ? 1.0
                        : (mastery.points() - mastery.levelFloor()) / span;
                fraction = Math.max(0.0, Math.min(1.0, fraction));
            }
            int fillWidth = (int) Math.round(barWidth * fraction);
            if (fillWidth > 0) {
                graphics.fill(barX, y, barX + fillWidth, y + barHeight, COLOR_REACHED);
            }
            y += barHeight + 5;
        }
    }

    private void renderSkills(GuiGraphics graphics, int left, int top, int right, int bottom,
                              int mouseX, int mouseY) {
        skillHits.clear();
        slotHits.clear();
        presetHits.clear();
        CharacterInfoNetwork.Snapshot snapshot = CharacterInfoClientState.snapshot();
        if (snapshot == null) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.loading"),
                    this.width / 2, top + 8, COLOR_MUTED);
            return;
        }
        int gap = 8;
        int leftWidth = (int) ((right - left - gap) * (2.0 / 3.0));
        int listRight = left + leftWidth;
        int panelLeft = listRight + gap;
        skillsPanelLeft = panelLeft;
        skillsPanelTop = top;
        skillsPanelRight = right;
        skillsPanelBottom = bottom;

        int y = top;
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.header"),
                left, y, COLOR_MUTED);
        y += this.font.lineHeight + 3;

        int rowHeight = 22;
        for (PassiveLine passive : snapshot.passives()) {
            if (y + rowHeight > bottom) {
                break;
            }
            ResourceLocation id = ResourceLocation.tryParse(passive.id());
            Component name = id == null
                    ? Component.literal(passive.id())
                    : Component.translatable("skill." + id.getNamespace() + "." + id.getPath());
            Component status = Component.translatable(skillStatusKey(passive.unlocked(), passive.equipped()));
            List<Component> effects = decodeEffects(passive.effectJson());
            MutableComponent detail = Component.literal("");
            for (int i = 0; i < effects.size(); i++) {
                if (i > 0) {
                    detail.append(Component.literal(" / "));
                }
                detail.append(effects.get(i));
            }
            drawSkillRow(graphics, left, listRight, y, rowHeight, name, true, passive.level(),
                    passive.unlocked(), passive.equipped(), status, detail,
                    skillStatusColor(passive.unlocked(), passive.equipped()), mouseX, mouseY);
            skillHits.add(new SkillHit(left, y, listRight, y + rowHeight, true, passive.id(),
                    passive.unlocked(), passive.equipped()));
            y += rowHeight;
        }
        for (ActiveSkillLine active : snapshot.activeSkills()) {
            if (y + rowHeight > bottom) {
                break;
            }
            ResourceLocation id = ResourceLocation.tryParse(active.id());
            Component name = id == null
                    ? Component.literal(active.id())
                    : Component.translatable("skill." + id.getNamespace() + "." + id.getPath());
            Component status = Component.translatable(skillStatusKey(active.unlocked(), active.equipped()));
            MutableComponent detail = Component.literal("")
                    .append(Component.translatable("screen.riftcharms.skill.cooldown",
                            plainNumber(active.cooldownTicks() / 20.0)))
                    .append(Component.literal(" · "))
                    .append(Component.translatable("skill." + id.getNamespace() + "." + id.getPath() + ".desc"));
            drawSkillRow(graphics, left, listRight, y, rowHeight, name, false, active.level(),
                    active.unlocked(), active.equipped(), status, detail,
                    skillStatusColor(active.unlocked(), active.equipped()), mouseX, mouseY);
            skillHits.add(new SkillHit(left, y, listRight, y + rowHeight, false, active.id(),
                    active.unlocked(), active.equipped()));
            y += rowHeight;
        }
        if (y + this.font.lineHeight <= bottom) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.hint"),
                    left, y + 2, COLOR_MUTED);
        }

        // 右侧技能栏
        boolean dragOver = draggingSkill != null
                && inside(mouseX, mouseY, panelLeft, top, right, bottom);
        graphics.fill(panelLeft, top, right, bottom, 0x40000000);
        int borderColor = dragOver ? COLOR_REACHED : COLOR_BORDER;
        graphics.fill(panelLeft, top, right, top + 1, borderColor);
        graphics.fill(panelLeft, bottom - 1, right, bottom, borderColor);
        graphics.fill(panelLeft, top, panelLeft + 1, bottom, borderColor);
        graphics.fill(right - 1, top, right, bottom, borderColor);

        int panelContentLeft = panelLeft + 4;
        int panelContentRight = right - 4;
        int py = top + 4;
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.loadout_title"),
                panelContentLeft, py, COLOR_TITLE);
        py += this.font.lineHeight + 3;

        graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.passive_slots",
                snapshot.passiveSlotsUsed(), snapshot.passiveSlotsLimit()), panelContentLeft, py, COLOR_TITLE);
        py += this.font.lineHeight + 1;
        List<String> equippedPassiveIds = new ArrayList<>();
        for (PassiveLine passive : snapshot.passives()) {
            if (passive.equipped()) {
                equippedPassiveIds.add(passive.id());
            }
        }
        py = renderSlots(graphics, panelContentLeft, panelContentRight, py,
                equippedPassiveIds, snapshot.passiveSlotsLimit(), true, mouseX, mouseY);

        py += 3;
        if (py + this.font.lineHeight <= bottom) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.active_slots",
                    snapshot.activeSlotsUsed(), snapshot.activeSlotsLimit()), panelContentLeft, py, COLOR_TITLE);
            py += this.font.lineHeight + 1;
        }
        List<String> equippedActiveIds = new ArrayList<>();
        for (ActiveSkillLine active : snapshot.activeSkills()) {
            if (active.equipped()) {
                equippedActiveIds.add(active.id());
            }
        }
        py = renderSlots(graphics, panelContentLeft, panelContentRight, py,
                equippedActiveIds, snapshot.activeSlotsLimit(), false, mouseX, mouseY);

        py += 3;
        if (py + this.font.lineHeight <= bottom) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.presets"),
                    panelContentLeft, py, COLOR_TITLE);
            py += this.font.lineHeight + 2;
        }
        for (PresetLine preset : snapshot.presets()) {
            if (py + 15 > bottom) {
                break;
            }
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.preset.label",
                    preset.slot() + 1), panelContentLeft, py + 2, COLOR_TEXT);
            int buttonWidth = 20;
            int buttonHeight = 12;
            int loadX = panelContentRight - buttonWidth;
            int saveX = loadX - buttonWidth - 2;
            int buttonY = py + 1;
            drawPresetButton(graphics, saveX, buttonY, buttonWidth, buttonHeight,
                    Component.translatable("screen.riftcharms.skills.preset.save"), preset.saved(), mouseX, mouseY);
            presetHits.add(new PresetHit(saveX, buttonY, saveX + buttonWidth, buttonY + buttonHeight,
                    preset.slot(), true));
            drawPresetButton(graphics, loadX, buttonY, buttonWidth, buttonHeight,
                    Component.translatable("screen.riftcharms.skills.preset.load"), preset.saved(), mouseX, mouseY);
            presetHits.add(new PresetHit(loadX, buttonY, loadX + buttonWidth, buttonY + buttonHeight,
                    preset.slot(), false));
            py += 15;
        }

        if (draggingSkill != null) {
            ResourceLocation id = ResourceLocation.tryParse(draggingSkill.id());
            Component name = id == null
                    ? Component.literal(draggingSkill.id())
                    : Component.translatable("skill." + id.getNamespace() + "." + id.getPath());
            graphics.drawString(this.font, name, mouseX + 8, mouseY - 8, COLOR_WARN);
        }
    }

    private void drawSkillRow(GuiGraphics graphics, int left, int right, int y, int rowHeight,
                              Component name, boolean passive, int level, boolean unlocked,
                              boolean equipped, Component status, Component detail,
                              int statusColor, int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, left, y, right, y + rowHeight);
        if (hovered) {
            graphics.fill(left, y, right, y + rowHeight, COLOR_ROW_HOVER);
        }
        MutableComponent header = Component.literal("")
                .append(name)
                .append(Component.literal(" "))
                .append(Component.translatable(passive
                        ? "screen.riftcharms.skill.type_passive"
                        : "screen.riftcharms.skill.type_active"))
                .append(Component.literal("  Lv." + level));
        graphics.drawString(this.font, header, left + 4, y + 2, unlocked ? COLOR_TEXT : COLOR_MUTED);
        graphics.drawString(this.font, status, right - this.font.width(status) - 4, y + 2, statusColor);
        String detailText = this.font.plainSubstrByWidth(detail.getString(), right - left - 20);
        graphics.drawString(this.font, detailText, left + 12, y + 12, COLOR_MUTED);
    }

    private int renderSlots(GuiGraphics graphics, int left, int right, int y, List<String> ids,
                            int limit, boolean passive, int mouseX, int mouseY) {
        for (int i = 0; i < limit; i++) {
            if (y + 17 > skillsPanelBottom) {
                return y;
            }
            String id = i < ids.size() ? ids.get(i) : null;
            boolean hovered = inside(mouseX, mouseY, left, y, right, y + 16);
            if (hovered) {
                graphics.fill(left, y, right, y + 16, COLOR_ROW_HOVER);
            }
            Component label;
            if (id == null) {
                label = Component.translatable("screen.riftcharms.skills.slot.empty");
                graphics.drawString(this.font, label, left + 4, y + 3, COLOR_MUTED);
            } else {
                ResourceLocation parsed = ResourceLocation.tryParse(id);
                label = parsed == null
                        ? Component.literal(id)
                        : Component.translatable("skill." + parsed.getNamespace() + "." + parsed.getPath());
                graphics.drawString(this.font, label, left + 4, y + 3, COLOR_TEXT);
                slotHits.add(new SlotHit(left, y, right, y + 16, passive, id));
            }
            y += 17;
        }
        return y;
    }

    private void drawPresetButton(GuiGraphics graphics, int x, int y, int width, int height,
                                  Component label, boolean enabled, int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, x, y, x + width, y + height);
        int fill = !enabled ? 0x20FFFFFF : hovered ? 0x60FFFFFF : 0x30FFFFFF;
        graphics.fill(x, y, x + width, y + height, fill);
        int border = enabled ? COLOR_BORDER : 0xFF555555;
        graphics.fill(x, y, x + width, y + 1, border);
        graphics.fill(x, y + height - 1, x + width, y + height, border);
        graphics.fill(x, y, x + 1, y + height, border);
        graphics.fill(x + width - 1, y, x + width, y + height, border);
        int color = enabled ? COLOR_TEXT : COLOR_MUTED;
        graphics.drawString(this.font, label, x + (width - this.font.width(label)) / 2,
                y + (height - this.font.lineHeight) / 2 + 1, color);
    }

    private static String skillStatusKey(boolean unlocked, boolean equipped) {
        if (!unlocked) {
            return "screen.riftcharms.skill.status.locked";
        }
        if (equipped) {
            return "screen.riftcharms.skill.status.equipped";
        }
        return "screen.riftcharms.skill.status.available";
    }

    private static int skillStatusColor(boolean unlocked, boolean equipped) {
        if (!unlocked) {
            return COLOR_MUTED;
        }
        return equipped ? COLOR_REACHED : COLOR_TEXT;
    }

    private static boolean inside(double px, double py, int x1, int y1, int x2, int y2) {
        return px >= x1 && px <= x2 && py >= y1 && py <= y2;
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
