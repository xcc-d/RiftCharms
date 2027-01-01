package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.RiftCharms;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 熟练度与被动系统事件入口：数据包重载与战斗行为累计（roadmap P0-T06）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AffixEvents {

    private AffixEvents() {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new ProficiencyReloadListener());
        event.addListener(new PassiveReloadListener());
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0.0F) {
            return;
        }
        if (!(event.getSource().getDirectEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getEntity() == player) {
            return;
        }
        ProficiencyManager.awardDamage(player, event.getAmount());
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getEntity() == player) {
            return;
        }
        ProficiencyManager.awardLowHealthKill(player);
    }
}
