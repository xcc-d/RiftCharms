package com.xcc.riftcharms.client;

import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.xcc.riftcharms.RiftCharms;

/**
 * 客户端按键注册（roadmap P0-T12）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CharacterInfoClient {

    public static final KeyMapping OPEN_PANEL = new KeyMapping(
            "key.riftcharms.character_panel",
            InputConstants.KEY_B,
            "key.categories.riftcharms");

    private CharacterInfoClient() {
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_PANEL);
    }
}
