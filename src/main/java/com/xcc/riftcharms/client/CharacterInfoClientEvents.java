package com.xcc.riftcharms.client;

import com.xcc.riftcharms.RiftCharms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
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
        if (!(screen instanceof ICuriosScreen)) {
            return;
        }
        int buttonWidth = 72;
        int buttonHeight = 18;
        int x = Math.min(screen.width / 2 + 92, screen.width - buttonWidth - 4);
        int y = Math.max(4, screen.height / 2 - 78);
        Button button = Button.builder(
                        Component.translatable("screen.riftcharms.character_info.button"),
                        ignored -> Minecraft.getInstance().setScreen(new CharacterInfoScreen()))
                .bounds(x, y, buttonWidth, buttonHeight)
                .build();
        event.addListener(button);
    }
}
