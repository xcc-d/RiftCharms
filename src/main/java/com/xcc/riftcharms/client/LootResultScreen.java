package com.xcc.riftcharms.client;

import com.xcc.riftcharms.dungeon.DungeonNetwork;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Boss 战利品结算界面：展示本次每人独立获得的物品（物品已放入背包/掉落）。 */
public class LootResultScreen extends Screen {

    private final List<DungeonNetwork.LootLine> loot;

    public LootResultScreen(List<DungeonNetwork.LootLine> loot) {
        super(Component.translatable("screen.riftcharms.loot.title"));
        this.loot = loot;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        this.addRenderableWidget(Button.builder(Component.translatable("screen.riftcharms.loot.confirm"),
                        ignored -> this.onClose())
                .bounds(this.width / 2 - 50, this.height / 2 + 80, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        int centerX = this.width / 2;
        graphics.drawCenteredString(this.font, this.title, centerX, this.height / 2 - 90, 0xFFFFFF);
        int y = this.height / 2 - 64;
        for (DungeonNetwork.LootLine line : loot) {
            ResourceLocation id = ResourceLocation.tryParse(line.itemId());
            Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
            ItemStack stack = new ItemStack(item, Math.max(1, line.count()));
            graphics.renderItem(stack, centerX - 110, y - 4);
            graphics.drawString(this.font, stack.getHoverName().getString() + " ×" + stack.getCount(),
                    centerX - 88, y, 0xE0E0E0);
            y += 20;
            if (y > this.height / 2 + 60) {
                break;
            }
        }
        if (loot.isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.riftcharms.loot.empty"),
                    centerX, this.height / 2, 0x9A9A9A);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
