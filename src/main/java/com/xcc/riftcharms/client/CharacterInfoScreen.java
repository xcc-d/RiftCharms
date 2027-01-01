package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonManager;
import com.xcc.riftcharms.dungeon.DungeonNetwork;
import com.xcc.riftcharms.dungeon.TalentNetwork;
import com.xcc.riftcharms.dungeon.TalentNetwork.TalentNodeLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.ActiveSkillLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.MasteryLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.PassiveLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.PresetLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.Snapshot;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.TagLine;
import com.xcc.riftcharms.tag.CharacterInfoNetwork.TierLine;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * 角色信息面板：顶部页签切换羁绊 / 熟练度 / 技能（roadmap P0-T12 / P0-T06 / P0-T07）。
 *
 * <p>熟练度页只展示各行为进度条的等级与整数经验进度；技能页左侧 2/3 中，最左列为熟练度类型按钮，
 * 中间列出选中类型下的被动/主动技能（组内按等级从上到下排序），右侧 1/3 为被动/主动技能栏与命名预设
 * （保存按钮 + 预设列表对话框：搜索、删除、点击读取）。鼠标悬停技能行或已装配技能槽时显示完整效果提示。
 */
public class CharacterInfoScreen extends Screen {

    private enum Tab {
        BONDS("screen.riftcharms.tab.bonds"),
        MASTERY("screen.riftcharms.tab.mastery"),
        SKILLS("screen.riftcharms.tab.skills"),
        TALENTS("screen.riftcharms.tab.talents");

        private final String translationKey;

        Tab(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    private enum Modal {
        NONE,
        SAVE_PRESET,
        PRESET_LIST
    }

    private enum InputField {
        NONE,
        SAVE_NAME,
        PRESET_SEARCH
    }

    private enum RightButton {
        OPEN_SAVE,
        OPEN_PRESETS
    }

    private enum ModalAction {
        FOCUS_SAVE_NAME,
        SAVE_CONFIRM,
        SAVE_CANCEL,
        FOCUS_SEARCH,
        CLOSE_PRESETS
    }

    private record SkillHit(int x1, int y1, int x2, int y2, boolean passive, String id,
                            boolean unlocked, boolean equipped) {
    }

    private record SlotHit(int x1, int y1, int x2, int y2, boolean passive, String id) {
    }

    private record RightButtonHit(int x1, int y1, int x2, int y2, RightButton button) {
    }

    private record ModalButtonHit(int x1, int y1, int x2, int y2, ModalAction action) {
    }

    private record PresetHit(int x1, int y1, int x2, int y2, int presetId, boolean delete) {
    }

    private record CategoryHit(int x1, int y1, int x2, int y2, String trackId) {
    }

    private record TalentHit(int x1, int y1, int x2, int y2, String action) {
    }

    private record TreeNodeHit(String id, int x, int y, int radius, boolean allocated) {
    }

    private record SkillGroup(String trackId, Component trackName, int level, int maxLevel,
                              List<PassiveLine> passives, List<ActiveSkillLine> actives) {
    }

    private static final int DEFAULT_WIDTH = 480;
    private static final int DEFAULT_HEIGHT = 300;
    private static final int COLOR_PANEL = 0xD0101010;
    private static final int COLOR_BORDER = 0xFF8A8A8A;
    private static final int COLOR_TITLE = 0xFFFFFFFF;
    private static final int COLOR_TEXT = 0xFFE0E0E0;
    private static final int COLOR_MUTED = 0xFF9A9A9A;
    private static final int COLOR_REACHED = 0xFF7CFF7C;
    private static final int COLOR_PASSIVE = 0xFF8CE8FF;
    private static final int COLOR_ACTIVE = 0xFFFFB86B;
    private static final int COLOR_WARN = 0xFFFFD37A;
    private static final int COLOR_DELETE = 0xFFFF7C7C;
    private static final int COLOR_ROW_HOVER = 0x40FFFFFF;
    private static final int COLOR_BAR_BG = 0xFF333333;
    private static final int COLOR_INPUT_BG = 0xFF1E1E1E;
    private static final int COLOR_INPUT_BORDER = 0xFFB0B0B0;
    private static final int COLOR_MODAL_BG = 0xFF141414;
    private static final int COLOR_MODAL_LIST_BG = 0xFF0A0A0A;
    private static final int CATEGORY_WIDTH = 62;
    private static final int CATEGORY_HEIGHT = 20;
    private static final int CATEGORY_GAP = 3;
    private static final int SKILL_ROW_HEIGHT = 22;
    private static final int GROUP_HEADER_HEIGHT = 15;
    private static final int GROUP_EMPTY_HEIGHT = 16;
    private static final int PRESET_ROW_HEIGHT = 30;
    private static final int MAX_INPUT_LENGTH = 32;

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
    private final List<RightButtonHit> rightButtonHits = new ArrayList<>();
    private final List<ModalButtonHit> modalButtonHits = new ArrayList<>();
    private final List<PresetHit> presetHits = new ArrayList<>();
    private final List<CategoryHit> categoryHits = new ArrayList<>();
    private final List<TalentHit> talentHits = new ArrayList<>();
    private final List<TreeNodeHit> treeNodeHits = new ArrayList<>();
    private float treeZoom = 0.55f;
    private double treePanX;
    private double treePanY;
    private boolean treeDragging;
    private boolean treeDragged;
    private double treeDragStartX;
    private double treeDragStartY;
    private double treeDragPanX;
    private double treeDragPanY;
    private int treeViewLeft;
    private int treeViewTop;
    private int treeViewRight;
    private int treeViewBottom;
    private SkillHit draggingSkill;
    private double dragStartX;
    private double dragStartY;

    private int skillListLeft;
    private int skillListRight;
    private int skillListTop;
    private int skillListBottom;
    private int skillScroll;
    private int skillMaxScroll;
    private String selectedSkillTrack;
    private int categoryScroll;
    private int categoryMaxScroll;
    private int categoryLeft;
    private int categoryRight;
    private int categoryTop;
    private int categoryBottom;
    private List<Component> hoveredSkillTooltip;

    private Modal modal = Modal.NONE;
    private InputField activeInput = InputField.NONE;
    private String saveNameInput = "";
    private String searchInput = "";
    private int presetScroll;
    private int presetMaxScroll;
    private int modalListX;
    private int modalListY;
    private int modalListRight;
    private int modalListBottom;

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
        tabWidth = (panelWidth - 32) / 4;
        int x = panelLeft + 8;
        for (Tab tab : Tab.values()) {
            Button button = Button.builder(Component.translatable(tab.translationKey),
                            ignored -> {
                                this.activeTab = tab;
                                if (tab == Tab.TALENTS) {
                                    TalentNetwork.requestSnapshot();
                                }
                            })
                    .bounds(x, tabY, tabWidth, 20)
                    .build();
            this.addRenderableWidget(button);
            x += tabWidth + 4;
        }
        if (this.minecraft != null && this.minecraft.player != null
                && this.minecraft.player.level().dimension().equals(DungeonManager.RIFT_DIMENSION)) {
            this.addRenderableWidget(Button.builder(
                            Component.translatable("screen.riftcharms.dungeon.exit_button"),
                            ignored -> {
                                DungeonNetwork.sendAbandon();
                                this.onClose();
                            })
                    .bounds(panelLeft + panelWidth - 64, panelTop + 4, 58, 16)
                    .build());
        }
        CharacterInfoNetwork.requestSnapshot();
        TalentNetwork.requestSnapshot();
    }

    public void onTalentSnapshotUpdated() {
        // 下一次帧渲染自动读取最新天赋快照
    }

    public void onSnapshotUpdated() {
        // 下一次帧渲染自动读取最新快照
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (modal != Modal.NONE) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeModal();
                return true;
            }
            if (modal == Modal.SAVE_PRESET
                    && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
                submitSavePreset();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                backspaceActiveInput();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_V && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0
                    && this.minecraft != null) {
                appendToActiveInput(this.minecraft.keyboardHandler.getClipboard());
                return true;
            }
            return true;
        }
        int panelKey = CharacterInfoClient.OPEN_PANEL.getKey().getValue();
        int inventoryKey = this.minecraft == null
                ? GLFW.GLFW_KEY_E
                : this.minecraft.options.keyInventory.getKey().getValue();
        if (keyCode == panelKey || keyCode == inventoryKey) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (modal != Modal.NONE) {
            if (activeInput != InputField.NONE && !Character.isISOControl(codePoint)) {
                appendToActiveInput(new String(Character.toChars(codePoint)));
            }
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (modal != Modal.NONE) {
            handleModalClick(mouseX, mouseY);
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && activeTab == Tab.TALENTS) {
            for (TalentHit hit : talentHits) {
                if (inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                    if ("respec".equals(hit.action())) {
                        TalentNetwork.respec();
                    }
                    return true;
                }
            }
            if (inside(mouseX, mouseY, treeViewLeft, treeViewTop, treeViewRight, treeViewBottom)) {
                treeDragging = true;
                treeDragged = false;
                treeDragStartX = mouseX;
                treeDragStartY = mouseY;
                treeDragPanX = treePanX;
                treeDragPanY = treePanY;
                return true;
            }
            return false;
        }
        if (button != 0 || activeTab != Tab.SKILLS) {
            return false;
        }
        for (CategoryHit hit : categoryHits) {
            if (inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                if (!hit.trackId().equals(selectedSkillTrack)) {
                    selectedSkillTrack = hit.trackId();
                    skillScroll = 0;
                }
                return true;
            }
        }
        for (RightButtonHit hit : rightButtonHits) {
            if (inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                if (hit.button() == RightButton.OPEN_SAVE) {
                    openSaveModal();
                } else {
                    openPresetListModal();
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
            if (inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())
                    && inside(mouseX, mouseY, skillListLeft, skillListTop,
                            skillListRight, skillListBottom)) {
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
        if (treeDragging && button == 0) {
            double dx = mouseX - treeDragStartX;
            double dy = mouseY - treeDragStartY;
            if (Math.hypot(dx, dy) > 4.0) {
                treeDragged = true;
            }
            treePanX = treeDragPanX + dx;
            treePanY = treeDragPanY + dy;
            return true;
        }
        if (draggingSkill != null) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && treeDragging) {
            treeDragging = false;
            if (!treeDragged) {
                TreeNodeHit nearest = null;
                double nearestDistance = Double.MAX_VALUE;
                for (TreeNodeHit hit : treeNodeHits) {
                    double distance = Math.hypot(mouseX - hit.x(), mouseY - hit.y());
                    if (distance <= hit.radius() && distance < nearestDistance) {
                        nearest = hit;
                        nearestDistance = distance;
                    }
                }
                if (nearest != null && !nearest.allocated()) {
                    TalentNetwork.allocate(nearest.id());
                }
            }
            return true;
        }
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
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (modal == Modal.PRESET_LIST) {
            if (inside(mouseX, mouseY, modalListX, modalListY, modalListRight, modalListBottom)) {
                presetScroll = clamp(presetScroll - (int) Math.round(delta * 24), 0, presetMaxScroll);
            }
            return true;
        }
        if (modal == Modal.SAVE_PRESET) {
            return true;
        }
        if (activeTab == Tab.TALENTS) {
            if (inside(mouseX, mouseY, treeViewLeft, treeViewTop, treeViewRight, treeViewBottom)) {
                double factor = Math.exp(delta * 0.15);
                treeZoom = (float) Math.max(0.35, Math.min(1.8, treeZoom * factor));
                return true;
            }
            return false;
        }
        if (activeTab == Tab.SKILLS) {
            int step = (int) Math.round(delta * 24);
            if (categoryMaxScroll > 0
                    && inside(mouseX, mouseY, categoryLeft, categoryTop, categoryRight, categoryBottom)) {
                categoryScroll = clamp(categoryScroll - step, 0, categoryMaxScroll);
                return true;
            }
            boolean overCategory = inside(mouseX, mouseY, categoryLeft, categoryTop,
                    categoryRight, categoryBottom);
            if (overCategory || inside(mouseX, mouseY, skillListLeft, skillListTop,
                    skillListRight, skillListBottom)) {
                skillScroll = clamp(skillScroll - step, 0, skillMaxScroll);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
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
        if (modal == Modal.NONE) {
            switch (activeTab) {
                case BONDS -> renderBonds(graphics, contentLeft, contentTop, contentRight, contentBottom);
                case MASTERY -> renderMastery(graphics, contentLeft, contentTop, contentRight, contentBottom);
                case SKILLS -> renderSkills(graphics, contentLeft, contentTop, contentRight, contentBottom,
                        mouseX, mouseY);
                case TALENTS -> renderTalents(graphics, contentLeft, contentTop, contentRight, contentBottom,
                        mouseX, mouseY);
            }
        } else {
            renderModal(graphics, mouseX, mouseY);
        }
    }

    private void renderTalents(GuiGraphics graphics, int left, int top, int right, int bottom,
                               int mouseX, int mouseY) {
        talentHits.clear();
        treeNodeHits.clear();
        TalentNetwork.Snapshot snapshot = TalentClientState.snapshot();
        if (snapshot == null) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.loading"),
                    this.width / 2, top + 8, COLOR_MUTED);
            return;
        }
        int y = top;
        MutableComponent header = Component.literal("Lv." + snapshot.level() + "/" + snapshot.maxLevel() + "  ");
        if (snapshot.expToNext() < 0) {
            header.append(Component.translatable("screen.riftcharms.talent.max_level"));
        } else {
            header.append(snapshot.exp() + "/" + snapshot.expToNext());
        }
        header.append(Component.literal("  "));
        header.append(Component.translatable("screen.riftcharms.talent.points", snapshot.talentPoints()));
        graphics.drawString(this.font, header, left, y, COLOR_TITLE);
        // 洗点按钮
        int respecX = right - 62;
        graphics.fill(respecX, y - 2, respecX + 60, y + 11, 0xFF3A2A2A);
        graphics.fill(respecX, y - 2, respecX + 60, y - 1, COLOR_BORDER);
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.talent.respec"),
                respecX + 30, y, COLOR_WARN);
        talentHits.add(new TalentHit(respecX, y - 2, respecX + 60, y + 11, "respec"));
        y += this.font.lineHeight + 1;
        int barWidth = right - left;
        graphics.fill(left, y, left + barWidth, y + 4, COLOR_BAR_BG);
        double fraction = snapshot.expToNext() <= 0 ? 1.0
                : Math.max(0.0, Math.min(1.0, (double) snapshot.exp() / Math.max(1, snapshot.expToNext())));
        int fill = (int) Math.round(barWidth * fraction);
        if (fill > 0) {
            graphics.fill(left, y, left + fill, y + 4, COLOR_REACHED);
        }
        y += 10;

        treeViewLeft = left;
        treeViewTop = y;
        treeViewRight = right;
        treeViewBottom = bottom;
        graphics.fill(left, y, right, bottom, 0xFF151515);
        graphics.fill(left, y, right, y + 1, 0xFF444444);
        graphics.fill(left, bottom - 1, right, bottom, 0xFF444444);
        graphics.fill(left, y, left + 1, bottom, 0xFF444444);
        graphics.fill(right - 1, y, right, bottom, 0xFF444444);

        Map<String, TalentNodeLine> byId = new HashMap<>();
        for (TalentNodeLine node : snapshot.nodes()) {
            byId.put(node.id(), node);
        }
        double centerX = (left + right) / 2.0 + treePanX;
        double centerY = (y + bottom) / 2.0 + treePanY;
        double worldCenterY = 60.0;

        graphics.enableScissor(left + 1, y + 1, right - 1, bottom - 1);
        // 连线
        for (TalentNodeLine node : snapshot.nodes()) {
            for (String connection : node.connections()) {
                if (node.id().compareTo(connection) >= 0) {
                    continue;
                }
                TalentNodeLine other = byId.get(connection);
                if (other == null) {
                    continue;
                }
                int color = node.allocated() && other.allocated() ? 0xFF6FD86F
                        : (node.allocated() || other.allocated() ? 0xFFB89A4A : 0xFF4A4A4A);
                drawTreeLine(graphics,
                        centerX + node.x() * treeZoom, centerY + (node.y() - worldCenterY) * treeZoom,
                        centerX + other.x() * treeZoom, centerY + (other.y() - worldCenterY) * treeZoom,
                        color);
            }
        }
        TalentNodeLine hovered = null;
        boolean mouseInsideTree = inside(mouseX, mouseY, left, y, right, bottom);
        // 节点
        for (TalentNodeLine node : snapshot.nodes()) {
            int sx = (int) Math.round(centerX + node.x() * treeZoom);
            int sy = (int) Math.round(centerY + (node.y() - worldCenterY) * treeZoom);
            int radius = switch (node.kind()) {
                case "start" -> 8;
                case "keystone" -> 8;
                case "notable" -> 6;
                default -> 5;
            };
            int color;
            if (node.allocated()) {
                color = node.kind().equals("keystone") ? 0xFFFFD37A
                        : (node.kind().equals("start") ? 0xFF8CE8FF : COLOR_REACHED);
            } else if (node.available()) {
                color = COLOR_WARN;
            } else {
                color = 0xFF666666;
            }
            boolean diamond = node.kind().equals("notable") || node.kind().equals("keystone");
            drawTalentNode(graphics, sx, sy, radius, color, 0xFF101010, diamond);
            if (!node.kind().equals("minor")) {
                Component name = Component.translatable(node.nameKey());
                graphics.drawCenteredString(this.font, name, sx, sy + radius + 3,
                        node.allocated() ? COLOR_TEXT : COLOR_MUTED);
            }
            treeNodeHits.add(new TreeNodeHit(node.id(), sx, sy, radius + 3, node.allocated()));
            if (mouseInsideTree && Math.hypot(mouseX - sx, mouseY - sy) <= radius + 4) {
                hovered = node;
            }
        }
        graphics.drawString(this.font, Component.translatable("screen.riftcharms.talent.hint"),
                left + 5, y + 5, COLOR_MUTED);
        graphics.disableScissor();

        if (hovered != null && modal == Modal.NONE) {
            graphics.renderComponentTooltip(this.font, buildTalentTooltip(snapshot, hovered, byId), mouseX, mouseY);
        }
    }

    private List<Component> buildTalentTooltip(TalentNetwork.Snapshot snapshot, TalentNodeLine node,
                                               Map<String, TalentNodeLine> byId) {
        List<Component> lines = new ArrayList<>();
        ChatFormatting nameColor = switch (node.kind()) {
            case "start" -> ChatFormatting.AQUA;
            case "keystone" -> ChatFormatting.GOLD;
            case "notable" -> ChatFormatting.YELLOW;
            default -> ChatFormatting.WHITE;
        };
        lines.add(Component.translatable(node.nameKey()).withStyle(nameColor));
        lines.add(Component.translatable("screen.riftcharms.talent.kind." + node.kind())
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(" · "))
                .append(Component.translatable("screen.riftcharms.talent.cost", node.cost())));
        if (!node.descriptionKey().isBlank()) {
            lines.add(Component.translatable(node.descriptionKey()).withStyle(ChatFormatting.GRAY));
        }
        if (!node.allocated()) {
            lines.add(Component.translatable("screen.riftcharms.talent.req.points",
                            node.cost(), snapshot.talentPoints())
                    .withStyle(snapshot.talentPoints() >= node.cost()
                            ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        if (!node.exclusiveGroup().isBlank()) {
            lines.add(Component.translatable("screen.riftcharms.talent.exclusive")
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        if (node.allocated()) {
            lines.add(Component.translatable("screen.riftcharms.talent.status.allocated")
                    .withStyle(ChatFormatting.GREEN));
        } else if (node.available()) {
            lines.add(Component.translatable("screen.riftcharms.talent.status.available")
                    .withStyle(ChatFormatting.GOLD));
        } else {
            lines.add(Component.translatable("screen.riftcharms.talent.status.locked")
                    .withStyle(ChatFormatting.RED));
            if (!hasAllocatedConnection(node, byId)) {
                lines.add(Component.translatable("screen.riftcharms.talent.needs_connection")
                        .withStyle(ChatFormatting.RED));
            }
            if (hasExclusiveConflict(node, snapshot.nodes())) {
                lines.add(Component.translatable("message.riftcharms.talent.exclusive_conflict")
                        .withStyle(ChatFormatting.RED));
            }
        }
        List<Component> effects = decodeEffects(node.effectJson());
        for (Component effect : effects) {
            lines.add(Component.literal("· ").withStyle(ChatFormatting.GRAY)
                    .append(effect.copy().withStyle(ChatFormatting.AQUA)));
        }
        return lines;
    }

    private static boolean hasAllocatedConnection(TalentNodeLine node, Map<String, TalentNodeLine> byId) {
        for (String connection : node.connections()) {
            TalentNodeLine other = byId.get(connection);
            if (other != null && other.allocated()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasExclusiveConflict(TalentNodeLine node, List<TalentNodeLine> nodes) {
        if (node.exclusiveGroup().isBlank()) {
            return false;
        }
        for (TalentNodeLine other : nodes) {
            if (!other.id().equals(node.id()) && other.allocated()
                    && node.exclusiveGroup().equals(other.exclusiveGroup())) {
                return true;
            }
        }
        return false;
    }

    private static void drawTalentNode(GuiGraphics graphics, int cx, int cy, int radius,
                                       int color, int border, boolean diamond) {
        if (diamond) {
            for (int dy = -radius; dy <= radius; dy++) {
                int half = radius - Math.abs(dy);
                graphics.fill(cx - half - 1, cy + dy, cx + half + 2, cy + dy + 1, border);
                graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
            }
        } else {
            graphics.fill(cx - radius - 1, cy - radius - 1, cx + radius + 2, cy + radius + 2, border);
            graphics.fill(cx - radius, cy - radius, cx + radius + 1, cy + radius + 1, color);
        }
    }

    private static void drawTreeLine(GuiGraphics graphics, double x1, double y1, double x2, double y2, int color) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        int steps = (int) Math.max(Math.abs(dx), Math.abs(dy));
        if (steps <= 0) {
            int x = (int) Math.round(x1);
            int y = (int) Math.round(y1);
            graphics.fill(x, y, x + 2, y + 2, color);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            int x = (int) Math.round(x1 + dx * i / steps);
            int y = (int) Math.round(y1 + dy * i / steps);
            graphics.fill(x, y, x + 2, y + 2, color);
        }
    }

    private void renderMastery(GuiGraphics graphics, int left, int top, int right, int bottom) {
        Snapshot snapshot = CharacterInfoClientState.snapshot();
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
                    .append(Component.literal("  " + mastery.points()));
            if (mastery.nextThreshold() >= 0) {
                line.append(Component.literal("/" + mastery.nextThreshold()));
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
                int span = mastery.nextThreshold() - mastery.levelFloor();
                fraction = span <= 0
                        ? 1.0
                        : (double) (mastery.points() - mastery.levelFloor()) / span;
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
        rightButtonHits.clear();
        categoryHits.clear();
        hoveredSkillTooltip = null;
        Snapshot snapshot = CharacterInfoClientState.snapshot();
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

        graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.header"),
                left, top, COLOR_MUTED);
        int hintY = bottom - this.font.lineHeight;
        int listTop = top + this.font.lineHeight + 4;
        int listBottom = hintY - 2;
        if (listBottom <= listTop) {
            listBottom = bottom;
        }

        List<SkillGroup> groups = buildSkillGroups(snapshot);
        SkillGroup selected = findSelectedGroup(groups);
        int categoryAreaRight = left + CATEGORY_WIDTH;
        categoryLeft = left;
        categoryRight = categoryAreaRight;
        categoryTop = listTop;
        categoryBottom = listBottom;

        // 最左侧：熟练度类型按钮
        int categoryTotalHeight = categoryContentHeight(groups);
        categoryMaxScroll = Math.max(0, categoryTotalHeight - (listBottom - listTop));
        categoryScroll = clamp(categoryScroll, 0, categoryMaxScroll);
        int categoryButtonRight = categoryAreaRight - 4;
        graphics.enableScissor(left, listTop, categoryAreaRight, listBottom);
        int categoryY = listTop - categoryScroll;
        for (SkillGroup group : groups) {
            int clippedTop = Math.max(categoryY, listTop);
            int clippedBottom = Math.min(categoryY + CATEGORY_HEIGHT, listBottom);
            if (clippedTop < clippedBottom) {
                boolean isSelected = selected != null && group.trackId().equals(selected.trackId());
                boolean hovered = inside(mouseX, mouseY, left, clippedTop, categoryButtonRight, clippedBottom);
                int fill = isSelected ? 0xFF2D5A2D : hovered ? 0xFF3A3A3A : 0xFF242424;
                graphics.fill(left, categoryY, categoryButtonRight, categoryY + CATEGORY_HEIGHT, fill);
                drawBorder(graphics, left, categoryY, categoryButtonRight, categoryY + CATEGORY_HEIGHT,
                        isSelected ? COLOR_REACHED : COLOR_BORDER);
                String label = this.font.plainSubstrByWidth(group.trackName().getString(),
                        Math.max(8, CATEGORY_WIDTH - 12));
                graphics.drawString(this.font, label,
                        left + (categoryButtonRight - left - this.font.width(label)) / 2,
                        categoryY + (CATEGORY_HEIGHT - this.font.lineHeight) / 2 + 1,
                        isSelected ? COLOR_TITLE : COLOR_TEXT);
                categoryHits.add(new CategoryHit(left, clippedTop, categoryButtonRight, clippedBottom,
                        group.trackId()));
            }
            categoryY += CATEGORY_HEIGHT + CATEGORY_GAP;
        }
        graphics.disableScissor();
        if (categoryMaxScroll > 0) {
            drawScrollbar(graphics, categoryAreaRight - 3, listTop, listBottom, categoryScroll,
                    categoryMaxScroll, listBottom - listTop);
        }

        // 中间：当前选中类型下的具体技能
        int skillsLeft = categoryAreaRight + 4;
        int skillsTop = listTop + GROUP_HEADER_HEIGHT;
        if (skillsTop >= listBottom) {
            skillsTop = listTop;
        }
        if (selected != null) {
            MutableComponent header = Component.literal("").append(selected.trackName());
            if (selected.maxLevel() > 0) {
                header.append(Component.literal("  Lv." + selected.level() + "/" + selected.maxLevel()));
            }
            int headerBottom = Math.min(skillsTop, listBottom);
            if (headerBottom > listTop) {
                graphics.fill(skillsLeft, listTop, listRight, headerBottom, 0x30FFFFFF);
                graphics.drawString(this.font, header, skillsLeft + 2, listTop + 3, COLOR_WARN);
            }
        }
        skillListLeft = skillsLeft;
        skillListRight = listRight;
        skillListTop = skillsTop;
        skillListBottom = listBottom;

        int contentHeight = selected == null ? 0 : singleGroupContentHeight(selected);
        skillMaxScroll = Math.max(0, contentHeight - (listBottom - skillsTop));
        skillScroll = clamp(skillScroll, 0, skillMaxScroll);

        int y = skillsTop - skillScroll;
        graphics.enableScissor(skillsLeft, skillsTop, listRight, listBottom);
        if (selected != null) {
            if (selected.passives().isEmpty() && selected.actives().isEmpty()) {
                graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.group.empty"),
                        skillsLeft + 8, y + 2, COLOR_MUTED);
            } else {
                for (PassiveLine passive : selected.passives()) {
                    if (y + SKILL_ROW_HEIGHT > skillsTop && y < listBottom) {
                        drawPassiveRow(graphics, skillsLeft, listRight, y, snapshot, passive, mouseX, mouseY);
                        skillHits.add(new SkillHit(skillsLeft, y, listRight, y + SKILL_ROW_HEIGHT, true,
                                passive.id(), passive.unlocked(), passive.equipped()));
                    }
                    y += SKILL_ROW_HEIGHT;
                }
                for (ActiveSkillLine active : selected.actives()) {
                    if (y + SKILL_ROW_HEIGHT > skillsTop && y < listBottom) {
                        drawActiveRow(graphics, skillsLeft, listRight, y, snapshot, active, mouseX, mouseY);
                        skillHits.add(new SkillHit(skillsLeft, y, listRight, y + SKILL_ROW_HEIGHT, false,
                                active.id(), active.unlocked(), active.equipped()));
                    }
                    y += SKILL_ROW_HEIGHT;
                }
            }
        }
        graphics.disableScissor();
        if (skillMaxScroll > 0) {
            drawScrollbar(graphics, listRight - 3, skillsTop, listBottom, skillScroll, skillMaxScroll,
                    listBottom - skillsTop);
        }
        String hint = Component.translatable("screen.riftcharms.skills.hint").getString();
        graphics.drawString(this.font, this.font.plainSubstrByWidth(hint, leftWidth), left, hintY, COLOR_MUTED);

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
                equippedPassiveIds, snapshot.passiveSlotsLimit(), true, snapshot, mouseX, mouseY);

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
                equippedActiveIds, snapshot.activeSlotsLimit(), false, snapshot, mouseX, mouseY);

        py += 3;
        if (py + this.font.lineHeight + 3 + 14 <= bottom) {
            graphics.drawString(this.font, Component.translatable("screen.riftcharms.skills.presets"),
                    panelContentLeft, py, COLOR_TITLE);
            py += this.font.lineHeight + 3;
            int innerWidth = panelContentRight - panelContentLeft;
            int saveWidth = 42;
            int listWidth = Math.max(40, innerWidth - saveWidth - 4);
            drawSmallButton(graphics, panelContentLeft, py, saveWidth, 14,
                    Component.translatable("screen.riftcharms.skills.preset.save_button"),
                    true, mouseX, mouseY);
            rightButtonHits.add(new RightButtonHit(panelContentLeft, py, panelContentLeft + saveWidth, py + 14,
                    RightButton.OPEN_SAVE));
            int listX = panelContentLeft + saveWidth + 4;
            Component listLabel = Component.translatable("screen.riftcharms.skills.preset.list_button")
                    .copy()
                    .append(Component.literal(" (" + snapshot.presets().size() + ")"));
            drawSmallButton(graphics, listX, py, listWidth, 14, listLabel, true, mouseX, mouseY);
            rightButtonHits.add(new RightButtonHit(listX, py, listX + listWidth, py + 14,
                    RightButton.OPEN_PRESETS));
        }

        if (draggingSkill != null) {
            Component name = skillName(draggingSkill.id());
            graphics.drawString(this.font, name, mouseX + 8, mouseY - 8, COLOR_WARN);
        }
        if (hoveredSkillTooltip != null && draggingSkill == null && modal == Modal.NONE) {
            graphics.renderComponentTooltip(this.font, hoveredSkillTooltip, mouseX, mouseY);
        }
    }

    private List<SkillGroup> buildSkillGroups(Snapshot snapshot) {
        Map<String, MasteryLine> masteryByTrack = new HashMap<>();
        for (MasteryLine mastery : snapshot.masteries()) {
            masteryByTrack.put(mastery.trackId(), mastery);
        }
        Map<String, List<PassiveLine>> passivesByTrack = new LinkedHashMap<>();
        Map<String, List<ActiveSkillLine>> activesByTrack = new LinkedHashMap<>();
        for (MasteryLine mastery : snapshot.masteries()) {
            passivesByTrack.computeIfAbsent(mastery.trackId(), ignored -> new ArrayList<>());
            activesByTrack.computeIfAbsent(mastery.trackId(), ignored -> new ArrayList<>());
        }
        for (PassiveLine passive : snapshot.passives()) {
            passivesByTrack.computeIfAbsent(passive.proficiency(), ignored -> new ArrayList<>()).add(passive);
            activesByTrack.computeIfAbsent(passive.proficiency(), ignored -> new ArrayList<>());
        }
        for (ActiveSkillLine active : snapshot.activeSkills()) {
            activesByTrack.computeIfAbsent(active.proficiency(), ignored -> new ArrayList<>()).add(active);
            passivesByTrack.computeIfAbsent(active.proficiency(), ignored -> new ArrayList<>());
        }

        List<SkillGroup> groups = new ArrayList<>();
        for (Map.Entry<String, List<PassiveLine>> entry : passivesByTrack.entrySet()) {
            String trackId = entry.getKey();
            List<PassiveLine> passives = new ArrayList<>(entry.getValue());
            passives.sort(Comparator.comparingInt(PassiveLine::level).thenComparing(PassiveLine::id));
            List<ActiveSkillLine> actives = new ArrayList<>(
                    activesByTrack.getOrDefault(trackId, List.of()));
            actives.sort(Comparator.comparingInt(ActiveSkillLine::level).thenComparing(ActiveSkillLine::id));
            MasteryLine mastery = masteryByTrack.get(trackId);
            groups.add(new SkillGroup(trackId, trackName(trackId),
                    mastery == null ? 0 : mastery.level(),
                    mastery == null ? 0 : mastery.maxLevel(),
                    List.copyOf(passives), List.copyOf(actives)));
        }
        return groups;
    }

    private SkillGroup findSelectedGroup(List<SkillGroup> groups) {
        if (groups.isEmpty()) {
            return null;
        }
        if (selectedSkillTrack != null) {
            for (SkillGroup group : groups) {
                if (group.trackId().equals(selectedSkillTrack)) {
                    return group;
                }
            }
        }
        SkillGroup chosen = null;
        for (SkillGroup group : groups) {
            if (!group.passives().isEmpty() || !group.actives().isEmpty()) {
                chosen = group;
                break;
            }
        }
        if (chosen == null) {
            chosen = groups.get(0);
        }
        selectedSkillTrack = chosen.trackId();
        return chosen;
    }

    private int categoryContentHeight(List<SkillGroup> groups) {
        if (groups.isEmpty()) {
            return 0;
        }
        return groups.size() * CATEGORY_HEIGHT + (groups.size() - 1) * CATEGORY_GAP;
    }

    private int singleGroupContentHeight(SkillGroup group) {
        int count = group.passives().size() + group.actives().size();
        return count == 0 ? GROUP_EMPTY_HEIGHT : count * SKILL_ROW_HEIGHT;
    }

    private void drawPassiveRow(GuiGraphics graphics, int left, int right, int y, Snapshot snapshot,
                                PassiveLine passive, int mouseX, int mouseY) {
        Component name = skillName(passive.id());
        Component status = Component.translatable(skillStatusKey(passive.unlocked(), passive.equipped()));
        List<Component> effects = decodeEffects(passive.effectJson());
        MutableComponent detail = Component.literal("");
        for (int i = 0; i < effects.size(); i++) {
            if (i > 0) {
                detail.append(Component.literal(" / "));
            }
            detail.append(effects.get(i));
        }
        List<Component> tooltip = buildPassiveTooltip(snapshot, passive);
        drawSkillRow(graphics, left, right, y, name, true, passive.level(), passive.unlocked(),
                status, detail, skillStatusColor(passive.unlocked(), passive.equipped()), tooltip,
                mouseX, mouseY);
    }

    private void drawActiveRow(GuiGraphics graphics, int left, int right, int y, Snapshot snapshot,
                               ActiveSkillLine active, int mouseX, int mouseY) {
        Component name = skillName(active.id());
        Component status = Component.translatable(skillStatusKey(active.unlocked(), active.equipped()));
        MutableComponent detail = Component.literal("")
                .append(Component.translatable("screen.riftcharms.skill.cooldown",
                        plainNumber(active.cooldownTicks() / 20.0)))
                .append(Component.literal(" · "))
                .append(Component.translatable("skill." + namespacePath(active.id()) + ".desc"));
        List<Component> tooltip = buildActiveTooltip(snapshot, active);
        drawSkillRow(graphics, left, right, y, name, false, active.level(), active.unlocked(),
                status, detail, skillStatusColor(active.unlocked(), active.equipped()), tooltip,
                mouseX, mouseY);
    }

    private void drawSkillRow(GuiGraphics graphics, int left, int right, int y,
                              Component name, boolean passive, int level, boolean unlocked,
                              Component status, Component detail,
                              int statusColor, List<Component> tooltip, int mouseX, int mouseY) {
        if (inside(mouseX, mouseY, left, y, right, y + SKILL_ROW_HEIGHT)) {
            graphics.fill(left, y, right, y + SKILL_ROW_HEIGHT, COLOR_ROW_HOVER);
            hoveredSkillTooltip = tooltip;
        }
        int nameColor = unlocked ? COLOR_TEXT : COLOR_MUTED;
        graphics.drawString(this.font, name, left + 4, y + 2, nameColor);
        int typeX = left + 4 + this.font.width(name) + 4;
        String badge = "[" + Component.translatable(passive
                ? "screen.riftcharms.skill.type_passive"
                : "screen.riftcharms.skill.type_active").getString() + "]";
        graphics.drawString(this.font, badge, typeX, y + 2, passive ? COLOR_PASSIVE : COLOR_ACTIVE);
        int levelX = typeX + this.font.width(badge) + 4;
        graphics.drawString(this.font, "Lv." + level, levelX, y + 2, COLOR_MUTED);
        graphics.drawString(this.font, status, right - this.font.width(status) - 4, y + 2, statusColor);
        String detailText = this.font.plainSubstrByWidth(detail.getString(), Math.max(10, right - left - 20));
        graphics.drawString(this.font, detailText, left + 12, y + 12, COLOR_MUTED);
    }

    private List<Component> buildPassiveTooltip(Snapshot snapshot, PassiveLine passive) {
        List<Component> lines = new ArrayList<>();
        lines.add(skillTooltipHeader(passive.id(), true, passive.level()));
        lines.add(skillTooltipStatus(passive.unlocked(), passive.equipped()));
        boolean masteryMet = masteryLevel(snapshot, passive.proficiency()) >= passive.level();
        lines.add(Component.translatable("screen.riftcharms.skill.tooltip.unlock",
                        trackName(passive.proficiency()), passive.level())
                .withStyle(masteryMet ? ChatFormatting.GRAY : ChatFormatting.RED));
        boolean riftMet = snapshot.riftLevel() >= passive.requiredRiftLevel();
        lines.add(Component.translatable("screen.riftcharms.skill.tooltip.unlock_rift",
                        passive.requiredRiftLevel(), snapshot.riftLevel())
                .withStyle(riftMet ? ChatFormatting.GRAY : ChatFormatting.RED));
        List<Component> effects = decodeEffects(passive.effectJson());
        if (effects.isEmpty()) {
            lines.add(Component.translatable("screen.riftcharms.skill.tooltip.no_effects")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable("screen.riftcharms.skill.tooltip.effects")
                    .withStyle(ChatFormatting.YELLOW));
            for (Component effect : effects) {
                lines.add(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY).append(effect));
            }
        }
        return lines;
    }

    private List<Component> buildActiveTooltip(Snapshot snapshot, ActiveSkillLine active) {
        List<Component> lines = new ArrayList<>();
        lines.add(skillTooltipHeader(active.id(), false, active.level()));
        lines.add(skillTooltipStatus(active.unlocked(), active.equipped()));
        lines.add(Component.translatable("screen.riftcharms.skill.cooldown",
                        plainNumber(active.cooldownTicks() / 20.0))
                .withStyle(ChatFormatting.GRAY));
        boolean masteryMet = masteryLevel(snapshot, active.proficiency()) >= active.level();
        lines.add(Component.translatable("screen.riftcharms.skill.tooltip.unlock",
                        trackName(active.proficiency()), active.level())
                .withStyle(masteryMet ? ChatFormatting.GRAY : ChatFormatting.RED));
        boolean riftMet = snapshot.riftLevel() >= active.requiredRiftLevel();
        lines.add(Component.translatable("screen.riftcharms.skill.tooltip.unlock_rift",
                        active.requiredRiftLevel(), snapshot.riftLevel())
                .withStyle(riftMet ? ChatFormatting.GRAY : ChatFormatting.RED));
        lines.add(Component.translatable("screen.riftcharms.skill.tooltip.active_effects")
                .withStyle(ChatFormatting.YELLOW));
        lines.add(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.translatable("skill." + namespacePath(active.id()) + ".desc")));
        return lines;
    }

    private static int masteryLevel(Snapshot snapshot, String trackId) {
        for (MasteryLine mastery : snapshot.masteries()) {
            if (mastery.trackId().equals(trackId)) {
                return mastery.level();
            }
        }
        return 0;
    }

    private Component skillTooltipHeader(String id, boolean passive, int level) {
        return Component.literal("")
                .append(skillName(id).copy().withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" [").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable(passive
                        ? "screen.riftcharms.skill.type_passive"
                        : "screen.riftcharms.skill.type_active").withStyle(passive
                        ? ChatFormatting.AQUA : ChatFormatting.GOLD))
                .append(Component.literal("]").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal(" Lv." + level).withStyle(ChatFormatting.GRAY));
    }

    private Component skillTooltipStatus(boolean unlocked, boolean equipped) {
        Component status = Component.translatable(skillStatusKey(unlocked, equipped));
        ChatFormatting color = !unlocked
                ? ChatFormatting.GRAY
                : equipped ? ChatFormatting.GREEN : ChatFormatting.WHITE;
        return Component.translatable("screen.riftcharms.skill.tooltip.status", status).withStyle(color);
    }

    private List<Component> buildTooltipById(Snapshot snapshot, String id, boolean passive) {
        if (passive) {
            for (PassiveLine line : snapshot.passives()) {
                if (line.id().equals(id)) {
                    return buildPassiveTooltip(snapshot, line);
                }
            }
        } else {
            for (ActiveSkillLine line : snapshot.activeSkills()) {
                if (line.id().equals(id)) {
                    return buildActiveTooltip(snapshot, line);
                }
            }
        }
        return null;
    }

    private int renderSlots(GuiGraphics graphics, int left, int right, int y, List<String> ids,
                            int limit, boolean passive, Snapshot snapshot, int mouseX, int mouseY) {
        for (int i = 0; i < limit; i++) {
            if (y + 17 > skillsPanelBottom) {
                return y;
            }
            String id = i < ids.size() ? ids.get(i) : null;
            boolean hovered = inside(mouseX, mouseY, left, y, right, y + 16);
            if (hovered) {
                graphics.fill(left, y, right, y + 16, COLOR_ROW_HOVER);
            }
            if (id == null) {
                Component label = Component.translatable("screen.riftcharms.skills.slot.empty");
                graphics.drawString(this.font, label, left + 4, y + 3, COLOR_MUTED);
            } else {
                graphics.drawString(this.font, skillName(id), left + 4, y + 3, COLOR_TEXT);
                slotHits.add(new SlotHit(left, y, right, y + 16, passive, id));
                if (hovered && hoveredSkillTooltip == null) {
                    hoveredSkillTooltip = buildTooltipById(snapshot, id, passive);
                }
            }
            y += 17;
        }
        return y;
    }

    private void openSaveModal() {
        modal = Modal.SAVE_PRESET;
        activeInput = InputField.SAVE_NAME;
        saveNameInput = defaultPresetName(CharacterInfoClientState.snapshot());
    }

    private void openPresetListModal() {
        modal = Modal.PRESET_LIST;
        activeInput = InputField.PRESET_SEARCH;
        searchInput = "";
        presetScroll = 0;
    }

    private void closeModal() {
        modal = Modal.NONE;
        activeInput = InputField.NONE;
        modalButtonHits.clear();
        presetHits.clear();
    }

    private void submitSavePreset() {
        String name = saveNameInput.trim();
        CharacterInfoNetwork.savePreset(name);
        closeModal();
    }

    private void handleModalClick(double mouseX, double mouseY) {
        for (ModalButtonHit hit : modalButtonHits) {
            if (!inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                continue;
            }
            switch (hit.action()) {
                case FOCUS_SAVE_NAME -> activeInput = InputField.SAVE_NAME;
                case SAVE_CONFIRM -> submitSavePreset();
                case SAVE_CANCEL -> closeModal();
                case FOCUS_SEARCH -> activeInput = InputField.PRESET_SEARCH;
                case CLOSE_PRESETS -> closeModal();
            }
            return;
        }
        if (modal == Modal.PRESET_LIST) {
            for (PresetHit hit : presetHits) {
                if (!inside(mouseX, mouseY, hit.x1(), hit.y1(), hit.x2(), hit.y2())) {
                    continue;
                }
                if (hit.delete()) {
                    CharacterInfoNetwork.deletePreset(hit.presetId());
                } else {
                    CharacterInfoNetwork.loadPreset(hit.presetId());
                    closeModal();
                }
                return;
            }
        }
    }

    private void renderModal(GuiGraphics graphics, int mouseX, int mouseY) {
        modalButtonHits.clear();
        presetHits.clear();
        graphics.fill(0, 0, this.width, this.height, 0x66000000);
        if (modal == Modal.SAVE_PRESET) {
            renderSaveModal(graphics, mouseX, mouseY);
        } else if (modal == Modal.PRESET_LIST) {
            renderPresetListModal(graphics, mouseX, mouseY);
        }
    }

    private void renderSaveModal(GuiGraphics graphics, int mouseX, int mouseY) {
        int width = Math.min(260, panelWidth - 20);
        int height = 92;
        int x = (this.width - width) / 2;
        int y = (this.height - height) / 2;
        drawModalFrame(graphics, x, y, width, height);
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.skills.preset.save_title"),
                this.width / 2, y + 8, COLOR_TITLE);

        int inputX = x + 14;
        int inputY = y + 28;
        int inputWidth = width - 28;
        drawInputBox(graphics, inputX, inputY, inputWidth, 18, saveNameInput,
                "screen.riftcharms.skills.preset.name_placeholder",
                activeInput == InputField.SAVE_NAME, mouseX, mouseY);
        modalButtonHits.add(new ModalButtonHit(inputX, inputY, inputX + inputWidth, inputY + 18,
                ModalAction.FOCUS_SAVE_NAME));

        int buttonWidth = 60;
        int buttonY = y + height - 24;
        int confirmX = x + width / 2 - buttonWidth - 4;
        int cancelX = x + width / 2 + 4;
        drawSmallButton(graphics, confirmX, buttonY, buttonWidth, 16,
                Component.translatable("screen.riftcharms.skills.preset.confirm"), true, mouseX, mouseY);
        modalButtonHits.add(new ModalButtonHit(confirmX, buttonY, confirmX + buttonWidth, buttonY + 16,
                ModalAction.SAVE_CONFIRM));
        drawSmallButton(graphics, cancelX, buttonY, buttonWidth, 16,
                Component.translatable("screen.riftcharms.skills.preset.cancel"), true, mouseX, mouseY);
        modalButtonHits.add(new ModalButtonHit(cancelX, buttonY, cancelX + buttonWidth, buttonY + 16,
                ModalAction.SAVE_CANCEL));
    }

    private void renderPresetListModal(GuiGraphics graphics, int mouseX, int mouseY) {
        // 预设列表独占内容区，底层技能页在其打开期间不渲染，避免与技能列表重叠
        int width = Math.max(200, panelWidth - 24);
        int height = Math.max(150, panelHeight - 62);
        int x = panelLeft + 12;
        int y = tabY + 30;
        drawModalFrame(graphics, x, y, width, height);
        graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.skills.preset.list_title"),
                x + width / 2, y + 8, COLOR_TITLE);

        int closeWidth = 44;
        int closeX = x + width - closeWidth - 8;
        drawSmallButton(graphics, closeX, y + 5, closeWidth, 14,
                Component.translatable("screen.riftcharms.skills.preset.close"), true, mouseX, mouseY);
        modalButtonHits.add(new ModalButtonHit(closeX, y + 5, closeX + closeWidth, y + 19,
                ModalAction.CLOSE_PRESETS));

        int inputX = x + 14;
        int inputY = y + 26;
        int inputWidth = width - 28;
        drawInputBox(graphics, inputX, inputY, inputWidth, 18, searchInput,
                "screen.riftcharms.skills.preset.search_placeholder",
                activeInput == InputField.PRESET_SEARCH, mouseX, mouseY);
        modalButtonHits.add(new ModalButtonHit(inputX, inputY, inputX + inputWidth, inputY + 18,
                ModalAction.FOCUS_SEARCH));

        int listX = x + 12;
        int listY = y + 50;
        int listRight = x + width - 12;
        int listBottom = y + height - 10;
        modalListX = listX;
        modalListY = listY;
        modalListRight = listRight;
        modalListBottom = listBottom;
        graphics.fill(listX, listY, listRight, listBottom, COLOR_MODAL_LIST_BG);
        drawBorder(graphics, listX, listY, listRight, listBottom, COLOR_BORDER);

        Snapshot snapshot = CharacterInfoClientState.snapshot();
        List<PresetLine> allPresets = snapshot == null ? List.of() : snapshot.presets();
        List<PresetLine> filtered = new ArrayList<>();
        for (PresetLine preset : allPresets) {
            if (matchesSubsequence(searchInput, preset.name())) {
                filtered.add(preset);
            }
        }
        int viewportHeight = listBottom - listY;
        presetMaxScroll = Math.max(0, filtered.size() * PRESET_ROW_HEIGHT - viewportHeight);
        presetScroll = clamp(presetScroll, 0, presetMaxScroll);
        if (filtered.isEmpty()) {
            Component message = Component.translatable(allPresets.isEmpty()
                    ? "screen.riftcharms.skills.preset.empty"
                    : "screen.riftcharms.skills.preset.no_match");
            graphics.drawCenteredString(this.font, message, (listX + listRight) / 2,
                    listY + Math.max(10, viewportHeight / 2 - 4), COLOR_MUTED);
            return;
        }

        int deleteWidth = 34;
        int deleteHeight = 14;
        graphics.enableScissor(listX, listY, listRight, listBottom);
        int rowY = listY - presetScroll;
        for (PresetLine preset : filtered) {
            if (rowY + PRESET_ROW_HEIGHT > listY && rowY < listBottom) {
                boolean hovered = inside(mouseX, mouseY, listX, rowY, listRight, rowY + PRESET_ROW_HEIGHT);
                if (hovered) {
                    graphics.fill(listX, rowY, listRight, rowY + PRESET_ROW_HEIGHT, COLOR_ROW_HOVER);
                }
                String name = this.font.plainSubstrByWidth(preset.name(),
                        Math.max(10, listRight - listX - deleteWidth - 16));
                graphics.drawString(this.font, name, listX + 6, rowY + 4, COLOR_TEXT);
                String summary = formatPresetSummary(preset);
                String summaryText = this.font.plainSubstrByWidth(summary,
                        Math.max(10, listRight - listX - deleteWidth - 16));
                graphics.drawString(this.font, summaryText, listX + 6, rowY + 16, COLOR_MUTED);

                int deleteX = listRight - deleteWidth - 4;
                int deleteY = rowY + (PRESET_ROW_HEIGHT - deleteHeight) / 2;
                drawSmallButton(graphics, deleteX, deleteY, deleteWidth, deleteHeight,
                        Component.translatable("screen.riftcharms.skills.preset.delete"), true, mouseX, mouseY);
                presetHits.add(new PresetHit(deleteX, deleteY, deleteX + deleteWidth, deleteY + deleteHeight,
                        preset.id(), true));
                presetHits.add(new PresetHit(listX + 2, rowY + 2, deleteX - 4, rowY + PRESET_ROW_HEIGHT - 2,
                        preset.id(), false));
            }
            rowY += PRESET_ROW_HEIGHT;
        }
        graphics.disableScissor();
        if (presetMaxScroll > 0) {
            drawScrollbar(graphics, listRight - 4, listY, listBottom, presetScroll, presetMaxScroll,
                    viewportHeight);
        }
    }

    private void drawModalFrame(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, COLOR_MODAL_BG);
        drawBorder(graphics, x, y, x + width, y + height, COLOR_BORDER);
    }

    private static void drawBorder(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
        graphics.fill(x1, y1, x2, y1 + 1, color);
        graphics.fill(x1, y2 - 1, x2, y2, color);
        graphics.fill(x1, y1, x1 + 1, y2, color);
        graphics.fill(x2 - 1, y1, x2, y2, color);
    }

    private void drawInputBox(GuiGraphics graphics, int x, int y, int width, int height, String text,
                              String placeholderKey, boolean focused, int mouseX, int mouseY) {
        graphics.fill(x, y, x + width, y + height, COLOR_INPUT_BG);
        drawBorder(graphics, x, y, x + width, y + height, focused ? COLOR_REACHED : COLOR_INPUT_BORDER);
        String display = text.isEmpty() ? Component.translatable(placeholderKey).getString() : text;
        if (focused) {
            display = display + "_";
        }
        String clipped = this.font.plainSubstrByWidth(display, width - 10);
        graphics.drawString(this.font, clipped, x + 5, y + (height - this.font.lineHeight) / 2,
                text.isEmpty() ? COLOR_MUTED : COLOR_TEXT);
    }

    private void drawSmallButton(GuiGraphics graphics, int x, int y, int width, int height,
                                 Component label, boolean enabled, int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, x, y, x + width, y + height);
        int fill = !enabled ? 0x20FFFFFF : hovered ? 0x60FFFFFF : 0x30FFFFFF;
        graphics.fill(x, y, x + width, y + height, fill);
        int border = enabled ? COLOR_BORDER : 0xFF555555;
        drawBorder(graphics, x, y, x + width, y + height, border);
        int color = enabled ? COLOR_TEXT : COLOR_MUTED;
        String text = this.font.plainSubstrByWidth(label.getString(), Math.max(4, width - 4));
        graphics.drawString(this.font, text, x + (width - this.font.width(text)) / 2,
                y + (height - this.font.lineHeight) / 2 + 1, color);
    }

    private void drawScrollbar(GuiGraphics graphics, int x, int top, int bottom, int scroll, int maxScroll,
                               int viewportHeight) {
        graphics.fill(x, top, x + 2, bottom, 0x40FFFFFF);
        if (maxScroll <= 0 || viewportHeight <= 0) {
            return;
        }
        int thumbHeight = Math.max(12, (int) ((long) viewportHeight * viewportHeight / (viewportHeight + maxScroll)));
        int track = Math.max(1, viewportHeight - thumbHeight);
        int thumbY = top + (int) ((long) track * scroll / maxScroll);
        graphics.fill(x, thumbY, x + 2, thumbY + thumbHeight, COLOR_REACHED);
    }

    private void appendToActiveInput(String text) {
        if (activeInput == InputField.NONE || text == null || text.isEmpty()) {
            return;
        }
        String current = activeInput == InputField.SAVE_NAME ? saveNameInput : searchInput;
        StringBuilder builder = new StringBuilder(current);
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            if (Character.isISOControl(codePoint)) {
                continue;
            }
            if (builder.codePointCount(0, builder.length()) >= MAX_INPUT_LENGTH) {
                break;
            }
            builder.appendCodePoint(codePoint);
        }
        setActiveInput(builder.toString());
    }

    private void backspaceActiveInput() {
        if (activeInput == InputField.NONE) {
            return;
        }
        String current = activeInput == InputField.SAVE_NAME ? saveNameInput : searchInput;
        if (current.isEmpty()) {
            return;
        }
        int codePoint = current.codePointBefore(current.length());
        setActiveInput(current.substring(0, current.length() - Character.charCount(codePoint)));
    }

    private void setActiveInput(String value) {
        if (activeInput == InputField.SAVE_NAME) {
            saveNameInput = value;
        } else if (activeInput == InputField.PRESET_SEARCH) {
            searchInput = value;
            presetScroll = 0;
        }
    }

    private String defaultPresetName(Snapshot snapshot) {
        if (snapshot == null) {
            return Component.translatable("screen.riftcharms.skills.preset.name_empty").getString();
        }
        List<String> parts = new ArrayList<>();
        for (PassiveLine passive : snapshot.passives()) {
            if (passive.equipped()) {
                parts.add(skillName(passive.id()).getString());
            }
        }
        for (ActiveSkillLine active : snapshot.activeSkills()) {
            if (active.equipped()) {
                parts.add(skillName(active.id()).getString());
            }
        }
        if (parts.isEmpty()) {
            return Component.translatable("screen.riftcharms.skills.preset.name_empty").getString();
        }
        String joined = String.join("-", parts);
        int codePoints = joined.codePointCount(0, joined.length());
        if (codePoints > MAX_INPUT_LENGTH) {
            joined = joined.substring(0, joined.offsetByCodePoints(0, MAX_INPUT_LENGTH));
        }
        return joined;
    }

    private String formatPresetSummary(PresetLine preset) {
        String passives = preset.passives().isEmpty()
                ? "-"
                : String.join(" / ", preset.passives().stream()
                        .map(id -> skillName(id).getString()).toList());
        String actives = preset.actives().isEmpty()
                ? "-"
                : String.join(" / ", preset.actives().stream()
                        .map(id -> skillName(id).getString()).toList());
        return Component.translatable("screen.riftcharms.skills.preset.summary", passives, actives).getString();
    }

    /** 按字符顺序做子序列匹配（ab 可匹配 ab / axxb / xxab / xaxb；空查询匹配全部）。 */
    static boolean matchesSubsequence(String query, String text) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            return true;
        }
        String haystack = text == null ? "" : text.toLowerCase(Locale.ROOT);
        int matched = 0;
        for (int i = 0; i < haystack.length() && matched < needle.length(); i++) {
            if (haystack.charAt(i) == needle.charAt(matched)) {
                matched++;
            }
        }
        return matched == needle.length();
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

    private static Component skillName(String id) {
        ResourceLocation parsed = ResourceLocation.tryParse(id);
        if (parsed == null) {
            return Component.literal(id);
        }
        return Component.translatable("skill." + parsed.getNamespace() + "." + parsed.getPath());
    }

    private static String namespacePath(String id) {
        ResourceLocation parsed = ResourceLocation.tryParse(id);
        if (parsed == null) {
            return "unknown";
        }
        return parsed.getNamespace() + "." + parsed.getPath();
    }

    private static Component trackName(String trackId) {
        ResourceLocation parsed = ResourceLocation.tryParse(trackId);
        return parsed == null
                ? Component.literal(trackId)
                : Component.translatable("proficiency." + parsed.getNamespace() + "." + parsed.getPath());
    }

    private static boolean inside(double px, double py, int x1, int y1, int x2, int y2) {
        return px >= x1 && px <= x2 && py >= y1 && py <= y2;
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private void renderBonds(GuiGraphics graphics, int left, int top, int right, int bottom) {
        Snapshot snapshot = CharacterInfoClientState.snapshot();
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
