package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 地牢相关 Forge 事件入口：数据重载、会话 tick、死亡/倒地、传送门交互与退出清理。 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DungeonEvents {

    private DungeonEvents() {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new DungeonCatalog.DungeonsListener());
        event.addListener(new DungeonCatalog.RoomsListener());
        event.addListener(new DungeonCatalog.BossesListener());
        event.addListener(new ProgressionCatalog.LevelsListener());
        event.addListener(new ProgressionCatalog.TalentsListener());
        event.addListener(new ProgressionCatalog.MilestonesListener());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.getServer() != null) {
            DungeonManager.tick(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof ServerPlayer player) {
            MinecraftServer server = player.getServer();
            if (server != null && DungeonManager.isInDungeon(player)) {
                event.setCanceled(true);
                player.setHealth(1.0f);
                DungeonManager.onPlayerDeath(server, player);
            }
            return;
        }
        if (entity != null) {
            CompoundTag data = entity.getPersistentData();
            if (data.hasUUID("riftcharms_session")) {
                MinecraftServer server = entity.getServer();
                if (server != null) {
                    DungeonManager.onMobDeathForSession(server, data.getUUID("riftcharms_session"),
                            entity.getUUID(), data.getBoolean("riftcharms_boss"));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null
                && DungeonManager.isInDungeon(player)) {
            DungeonManager.onPortalBlock(player.getServer(), player, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null) {
            DungeonManager.onLogout(player.getServer(), player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null) {
            DungeonManager.onDimensionChanged(player.getServer(), player);
        }
    }
}
