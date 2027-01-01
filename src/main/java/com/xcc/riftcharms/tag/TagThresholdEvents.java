package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.RuleType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ShieldItem;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 阈值效果事件入口（roadmap P0-T04）：
 * 数据包重载监听、受伤触发条件效果与 6 件档规则判定。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TagThresholdEvents {

    private TagThresholdEvents() {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new TagThresholdReloadListener());
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0.0F) {
            return;
        }
        double multiplier = ThresholdEffectManager.damageTakenMultiplier(player);
        if (multiplier != 1.0) {
            event.setAmount((float) (event.getAmount() * multiplier));
        }
        ThresholdEffectManager.triggerOnDamaged(player);
    }

    @SubscribeEvent
    public static void onUseItem(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || !(event.getItem().getItem() instanceof ShieldItem)) {
            return;
        }
        boolean disabled = player instanceof ServerPlayer serverPlayer
                ? ThresholdEffectManager.hasRule(serverPlayer, RuleType.DISABLE_SHIELD)
                : TagRuleSync.isActiveOnClient(RuleType.DISABLE_SHIELD);
        if (disabled) {
            event.setCanceled(true);
        }
    }
}
