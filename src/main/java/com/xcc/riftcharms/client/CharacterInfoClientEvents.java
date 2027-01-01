package com.xcc.riftcharms.client;

import com.xcc.riftcharms.RiftCharms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ScreenEvent;
import top.theillusivec4.curios.api.client.ICuriosScreen;

/**
 * 客户端入口事件：快捷键打开面板、Curios 界面添加入口按钮（roadmap P0-T12）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CharacterInfoClientEvents {

    private CharacterInfoClientEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        while (CharacterInfoClient.OPEN_PANEL.consumeClick()) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.screen == null) {
                minecraft.setScreen(new CharacterInfoScreen());
            }
        }
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!(screen instanceof ICuriosScreen) || !(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        int buttonWidth = 72;
        int buttonHeight = 18;
        // 放在物品栏面板左下角外侧，避开状态效果图标与 Curios 面板
        int x = Math.max(4, container.getGuiLeft());
        int y = Math.min(screen.height - buttonHeight - 4,
                Math.max(4, container.getGuiTop() + container.getYSize() + 4));
        Button button = Button.builder(
                        Component.translatable("screen.riftcharms.character_info.button"),
                        ignored -> Minecraft.getInstance().setScreen(new CharacterInfoScreen()))
                .bounds(x, y, buttonWidth, buttonHeight)
                .build();
        event.addListener(button);
    }
}
