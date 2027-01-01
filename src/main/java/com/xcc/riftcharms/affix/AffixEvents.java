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
import net.minecraft.world.level.block.CropBlock;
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
 * 熟练度与技能数据事件入口：数据包重载与整数行为经验累计（roadmap P0-T06）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AffixEvents {

    private static final class MoveState {
        private final ResourceKey<Level> dimension;
        private double x;
        private double z;
        private double sprintBuffer;
        private double walkBuffer;

        private MoveState(ResourceKey<Level> dimension, double x, double z) {
            this.dimension = dimension;
            this.x = x;
            this.z = z;
        }
    }

    private static final Map<UUID, MoveState> MOVE_STATES = new HashMap<>();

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
            MOVE_STATES.remove(player.getUUID());
            return;
        }
        double x = player.getX();
        double z = player.getZ();
        MoveState state = MOVE_STATES.get(player.getUUID());
        if (state == null || !state.dimension.equals(player.level().dimension())) {
            MOVE_STATES.put(player.getUUID(), new MoveState(player.level().dimension(), x, z));
            return;
        }
        double dx = x - state.x;
        double dz = z - state.z;
        state.x = x;
        state.z = z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        // 忽略眨眼不动/瞬移/传送造成的异常位移
        if (distance <= 0.001 || distance > 5.0) {
            return;
        }
        if (player.isSprinting()) {
            state.sprintBuffer += distance;
            int blocks = (int) Math.floor(state.sprintBuffer);
            if (blocks > 0) {
                state.sprintBuffer -= blocks;
                ProficiencyManager.award(player, ProficiencyAction.SPRINT_DISTANCE, blocks);
            }
        } else {
            state.walkBuffer += distance;
            int blocks = (int) Math.floor(state.walkBuffer);
            if (blocks > 0) {
                state.walkBuffer -= blocks;
                ProficiencyManager.award(player, ProficiencyAction.WALK_DISTANCE, blocks);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0.0F) {
            return;
        }
        int amount = Math.max(1, Math.round(event.getAmount()));
        if (event.getSource().getDirectEntity() instanceof ServerPlayer attacker
                && event.getEntity() != attacker) {
            ProficiencyManager.award(attacker, ProficiencyAction.MELEE_DAMAGE, amount);
        }
        if (event.getEntity() instanceof ServerPlayer victim) {
            ProficiencyManager.award(victim, ProficiencyAction.DAMAGE_TAKEN, amount);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getSource().getDirectEntity() instanceof ServerPlayer player
                && event.getEntity() != player) {
            ProficiencyManager.award(player, ProficiencyAction.MOB_KILL, 1);
        }
    }

    @SubscribeEvent
    public static void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack stack = event.getItem();
        if (!stack.isEmpty() && stack.isEdible()) {
            ProficiencyManager.award(player, ProficiencyAction.EAT_FOOD, 1);
        }
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || event.isCanceled()) {
            return;
        }
        if (player.getMainHandItem().getItem() instanceof PickaxeItem) {
            ProficiencyManager.award(player, ProficiencyAction.MINE_BLOCK, 1);
        } else if (event.getState().getBlock() instanceof CropBlock crop && crop.isMaxAge(event.getState())) {
            ProficiencyManager.award(player, ProficiencyAction.HARVEST_CROP, 1);
        }
    }

    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            ProficiencyManager.award(player, ProficiencyAction.PLACE_BLOCK, 1);
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ProficiencyManager.clampAll(player);
            PassiveSelection.pruneInvalid(player);
            ActiveSkillSelection.pruneInvalid(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        MOVE_STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        MOVE_STATES.remove(event.getEntity().getUUID());
    }
}
