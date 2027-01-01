package com.xcc.riftcharms.client;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.dungeon.ModDungeonBlocks;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** 客户端渲染类型注册：自定义裂隙传送门使用半透明动画层（复用原版地狱门贴图）。 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RiftPortalClientSetup {

    private RiftPortalClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemBlockRenderTypes.setRenderLayer(
                ModDungeonBlocks.RIFT_PORTAL.get(), RenderType.translucent()));
    }
}
