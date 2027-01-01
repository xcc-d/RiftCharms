package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ProficiencyAction;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 熟练度与技能数据事件入口：数据包重载与行为经验累计（roadmap P0-T06）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AffixEvents {

    private record LastMove(ResourceKey<Level> dimension, double x, double z) {
    }

    private static final Map<UUID, LastMove> LAST_MOVES = new HashMap<>();

    private AffixEvents() {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new ProficiencyReloadListener());
        event.addListener(new PassiveReloadListener());
        event.addListener(new ActiveSkillReloadListener());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.isSpectator() || player.isFallFlying() || player.isPassenger()) {
            return;
        }
        double x = player.getX();
        double z = player.getZ();
        LastMove previous = LAST_MOVES.put(player.getUUID(),
                new LastMove(player.level().dimension(), x, z));
        if (previous == null || !previous.dimension().equals(player.level().dimension())) {
            return;
        }
        double dx = x - previous.x();
        double dz = z - previous.z();
        double distance = Math.sqrt(dx * dx + dz * dz);
        // 忽略瞬移/传送造成的异常位移
        if (distance <= 0.001 || distance > 5.0) {
            return;
        }
        ProficiencyManager.award(player,
                player.isSprinting() ? ProficiencyAction.SPRINT_DISTANCE : ProficiencyAction.WALK_DISTANCE,
                distance);
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0.0F) {
            return;
        }
        if (event.getSource().getDirectEntity() instanceof ServerPlayer attacker
                && event.getEntity() != attacker) {
            ProficiencyManager.award(attacker, ProficiencyAction.MELEE_DAMAGE, event.getAmount());
        }
        if (event.getEntity() instanceof ServerPlayer victim) {
            ProficiencyManager.award(victim, ProficiencyAction.DAMAGE_TAKEN, event.getAmount());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getSource().getDirectEntity() instanceof ServerPlayer player
                && event.getEntity() != player) {
            ProficiencyManager.award(player, ProficiencyAction.MOB_KILL, 1.0);
        }
    }

    @SubscribeEvent
    public static void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack stack = event.getItem();
        if (!stack.isEmpty() && stack.isEdible()) {
            ProficiencyManager.award(player, ProficiencyAction.EAT_FOOD, 1.0);
        }
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || event.isCanceled()) {
            return;
        }
        if (player.getMainHandItem().getItem() instanceof PickaxeItem) {
            ProficiencyManager.award(player, ProficiencyAction.MINE_BLOCK, 1.0);
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PassiveSelection.pruneInvalid(player);
            ActiveSkillSelection.pruneInvalid(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_MOVES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        LAST_MOVES.remove(event.getEntity().getUUID());
    }
}
