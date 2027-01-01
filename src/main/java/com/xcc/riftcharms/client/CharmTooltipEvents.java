package com.xcc.riftcharms.client;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.tag.TagTracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 物品栏悬停提示：展示饰品专属效果；内容过长时默认折叠，按住 Shift 查看完整描述（design D9.5）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CharmTooltipEvents {

    private static final int MAX_LINE_WIDTH = 190;
    private static final int COLLAPSED_MAX_LINES = 3;

    private CharmTooltipEvents() {
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) {
            return;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        List<Component> resonanceTags = stack.getTags()
                .filter(TagTracker::isRiftCharmTag)
                .sorted(Comparator.comparing(tag -> tag.location().getPath()))
                .map(tag -> Component.translatable("tag." + tag.location().getNamespace() + "."
                        + tag.location().getPath()))
                .collect(Collectors.toList());
        if (!resonanceTags.isEmpty()) {
            net.minecraft.network.chat.MutableComponent joined = Component.empty();
            for (int i = 0; i < resonanceTags.size(); i++) {
                if (i > 0) {
                    joined.append("、");
                }
                joined.append(resonanceTags.get(i));
            }
            event.getToolTip().add(Component.translatable("tooltip.riftcharms.resonance", joined)
                    .withStyle(ChatFormatting.AQUA));
        }
        List<Component> effects = ItemEffectClientState.effects(itemId);
        if (effects.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        List<String> allLines = new ArrayList<>();
        for (Component effect : effects) {
            List<String> wrapped = wrap(font, effect.getString(), MAX_LINE_WIDTH - font.width("• "));
            for (int i = 0; i < wrapped.size(); i++) {
                allLines.add((i == 0 ? "• " : "  ") + wrapped.get(i));
            }
        }
        if (allLines.isEmpty()) {
            return;
        }
        List<Component> tooltip = event.getToolTip();
        tooltip.add(Component.translatable("tooltip.riftcharms.effects.header").withStyle(ChatFormatting.GOLD));
        boolean expanded = Screen.hasShiftDown();
        int visibleLines = expanded ? allLines.size() : Math.min(allLines.size(), COLLAPSED_MAX_LINES);
        for (int i = 0; i < visibleLines; i++) {
            tooltip.add(Component.literal(allLines.get(i)).withStyle(ChatFormatting.GRAY));
        }
        if (!expanded && allLines.size() > COLLAPSED_MAX_LINES) {
            tooltip.add(Component.translatable("tooltip.riftcharms.effects.shift_hint")
                    .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
    }

    private static List<String> wrap(Font font, String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int currentWidth = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            String part = new String(Character.toChars(codePoint));
            int partWidth = font.width(part);
            if (currentWidth + partWidth > maxWidth && current.length() > 0) {
                lines.add(current.toString());
                current.setLength(0);
                currentWidth = 0;
            }
            current.append(part);
            currentWidth += partWidth;
            i += Character.charCount(codePoint);
        }
        if (current.length() > 0 || text.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }
}
