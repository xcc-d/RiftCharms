package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.TalentEffects;
import com.xcc.riftcharms.curio.CharmItem;
import com.xcc.riftcharms.curio.ModCharmItems;
import com.xcc.riftcharms.tag.TagThresholds;
import com.xcc.riftcharms.tag.TagTracker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

/**
 * 单次副本会话：负责楼层推进、房间摆放、刷怪、Boss 招式、倒地/复活、掉落与结算。
 */
final class DungeonSession {

    static final UUID NIL_UUID = new UUID(0L, 0L);
    private static final String KEY_SESSION = "riftcharms_session";
    private static final String KEY_FLOOR = "riftcharms_floor";
    private static final String KEY_BOSS = "riftcharms_boss";
    private static final DustParticleOptions RANGE_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.15f, 0.15f), 1.1f);

    final UUID sessionId = UUID.randomUUID();
    final DungeonCatalog.DungeonDef definition;
    final String difficultyName;
    final DungeonCatalog.DifficultyDef difficulty;
    final Set<UUID> members = new LinkedHashSet<>();
    final Map<UUID, Integer> deaths = new HashMap<>();
    final Map<UUID, Integer> portalHold = new HashMap<>();
    private final Map<UUID, DownedState> downed = new LinkedHashMap<>();
    private final Map<UUID, GameType> entryGameModes = new LinkedHashMap<>();
    private final Map<UUID, ExitPoint> exitPoints = new LinkedHashMap<>();
    private final Map<UUID, ReviveChannel> reviveChannels = new HashMap<>();
    private final Map<UUID, PendingSettlement> pendingSettlement = new LinkedHashMap<>();
    private final Map<UUID, Boolean> settlementInvulnerable = new HashMap<>();
    private final Set<UUID> branchDecisionPending = new java.util.HashSet<>();
    private final Set<UUID> mobUuids = new LinkedHashSet<>();
    private final Set<UUID> bossPlayers = new LinkedHashSet<>();
    private final int originX;
    private final int originZ;
    private final int originY = 64;
    private final int arenaIndex;
    private int floorIndex;
    private boolean branchRoom;
    private int branchUsedFloor = -1;
    private boolean floorCleared;
    private boolean finished;
    private boolean awaitingDeathExit;
    private int totalExp;
    private BlockState currentFloorState = Blocks.STONE_BRICKS.defaultBlockState();
    private Vec3 entryPoint;
    private Vec3 exitPoint;
    private Vec3 mainEntryPoint;
    private Vec3 mainExitPoint;
    private Vec3 branchEntryPoint;
    private Vec3 branchPortalPoint;
    private BlockPos exitMarker;
    private BlockPos branchMarker;
    private Vec3 branchAcceptPoint;
    private Vec3 branchLeavePoint;
    private BlockPos branchAcceptMarker;
    private BlockPos branchLeaveMarker;
    private UUID bossUuid;
    private ServerBossEvent bossBar;
    private int bossSkillIndex;
    private long nextBossAttackTick;
    private long bossExitDeadlineTick = -1;
    private long lastBossCountdownSecond = -1;
    private long telegraphEndTick;
    private DungeonCatalog.BossSkill activeSkill;
    private Vec3 telegraphCenter = Vec3.ZERO;
    private Vec3 telegraphDir = new Vec3(0, 0, 1);
    private final java.util.Random random = new java.util.Random();

    private record DownedState(GameType originalGameMode, boolean wasInvulnerable, Vec3 position,
                               float yaw, float pitch) {
    }

    private record ReviveChannel(UUID helperId, int ticks, Vec3 lastPos) {
    }

    private record ExitPoint(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
    }

    private record PendingSettlement(int exp, int deaths, int penaltyPercent) {
    }

    DungeonSession(DungeonCatalog.DungeonDef definition, String difficultyName,
                   DungeonCatalog.DifficultyDef difficulty, List<ServerPlayer> players, int arenaIndex) {
        this.definition = definition;
        this.difficultyName = difficultyName;
        this.difficulty = difficulty;
        this.arenaIndex = arenaIndex;
        this.originX = arenaIndex * 1024;
        this.originZ = 0;
        for (ServerPlayer player : players) {
            members.add(player.getUUID());
            deaths.put(player.getUUID(), 0);
            exitPoints.put(player.getUUID(), new ExitPoint(player.level().dimension(),
                    player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()));
            entryGameModes.put(player.getUUID(), player.gameMode.getGameModeForPlayer());
            // 地牢内统一冒险模式：禁止挖掘/放置方块（另由 DungeonEvents 兜底防爆/防流）
            player.setGameMode(GameType.ADVENTURE);
        }
    }

    Set<UUID> members() {
        return members;
    }

    int floorIndex() {
        return floorIndex;
    }

    boolean isBranchRoom() {
        return branchRoom;
    }

    boolean isFloorCleared() {
        return floorCleared;
    }

    boolean isFinished() {
        return finished;
    }

    int totalExp() {
        return totalExp;
    }

    boolean isDowned(UUID playerId) {
        return downed.containsKey(playerId);
    }

    int deathCount(UUID playerId) {
        return deaths.getOrDefault(playerId, 0);
    }

    int partySize() {
        return Math.max(1, members.size());
    }

    private double mobHealthScale() {
        return difficulty.mobHealth() * (1.0 + 0.5 * (partySize() - 1));
    }

    private double mobDamageScale() {
        return difficulty.mobDamage() * (1.0 + 0.25 * (partySize() - 1));
    }

    void start(MinecraftServer server) {
        loadFloor(server, 0, false);
    }

    // --------------------------------------------------------------------- 楼层与房间

    private DungeonCatalog.RoomTemplate pickRoom(List<ResourceLocation> pool) {
        List<DungeonCatalog.RoomTemplate> candidates = new ArrayList<>();
        if (pool != null) {
            for (ResourceLocation id : pool) {
                DungeonCatalog.RoomTemplate template = DungeonCatalog.room(id);
                if (template != null) {
                    candidates.add(template);
                }
            }
        }
        if (candidates.isEmpty()) {
            DungeonCatalog.RoomTemplate fallback = DungeonCatalog.room(new ResourceLocation(RiftCharms.MODID, "arena_a"));
            if (fallback != null) {
                return fallback;
            }
            return new DungeonCatalog.RoomTemplate(new ResourceLocation(RiftCharms.MODID, "arena_a"),
                    21, 21, 8, mc("stone_bricks"), mc("deepslate_bricks"), mc("polished_blackstone_bricks"),
                    mc("shroomlight"), List.of(new Vec3(10.5, 1, 10.5)), new Vec3(10.5, 1, 19.5),
                    new Vec3(10.5, 1, 1.5), new Vec3(18.5, 1, 18.5));
        }
        return candidates.get(random.nextInt(candidates.size()));
    }

    private static ResourceLocation mc(String path) {
        return new ResourceLocation("minecraft", path);
    }

    void loadFloor(MinecraftServer server, int index, boolean branch) {
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (level == null) {
            return;
        }
        removeBossBar(server);
        reviveAllDowned(server);
        floorIndex = index;
        branchRoom = branch;
        floorCleared = false;
        branchDecisionPending.clear();
        mobUuids.clear();
        bossUuid = null;
        activeSkill = null;
        telegraphEndTick = 0;
        portalHold.clear();

        if (branch) {
            DungeonCatalog.FloorDef floor = definition.floors().get(index);
            DungeonCatalog.RoomTemplate template = pickRoom(floor.branchRooms());
            int bx = originX + 200;
            buildRoom(level, template, bx, originZ);
            branchEntryPoint = point(bx, originZ, template.entry());
            branchAcceptPoint = point(bx, originZ, template.exit());
            branchAcceptMarker = marker(bx, originZ, template.exit(), template, level);
            // 祭坛放在房间中央（模板 exit 指向中心）；返回点放在入口左前方，避开四角立柱与落点
            int leaveLocalX = 4;
            int leaveLocalZ = Math.max(4, Math.min(template.depth() - 6,
                    (int) Math.floor(template.entry().z()) - 4));
            branchLeavePoint = new Vec3(bx + leaveLocalX + 0.5, originY + 1.0, originZ + leaveLocalZ + 0.5);
            branchLeaveMarker = marker(bx, originZ, template, leaveLocalX, leaveLocalZ, level);
            // 朝向房间中央，确保玩家进入后能直接看到中央祭坛与左前方返回点
            teleportMembers(server, branchEntryPoint, 180.0f);
            broadcast(Component.translatable("message.riftcharms.dungeon.branch_entered"));
            floorCleared = true;
            return;
        }

        DungeonCatalog.FloorDef floor = definition.floors().get(index);
        DungeonCatalog.RoomTemplate template = pickRoom(floor.rooms());
        currentFloorState = state(template.floorBlock(), Blocks.STONE_BRICKS.defaultBlockState());
        buildRoom(level, template, originX, originZ);
        entryPoint = point(originX, originZ, template.entry());
        exitPoint = point(originX, originZ, template.exit());
        mainEntryPoint = entryPoint;
        mainExitPoint = exitPoint;
        if (!floor.branch() || template.branchPortal() == null) {
            branchPortalPoint = null;
        } else {
            branchPortalPoint = point(originX, originZ, template.branchPortal());
        }
        exitMarker = null;
        branchMarker = null;
        branchAcceptMarker = null;
        branchLeaveMarker = null;
        teleportMembers(server, entryPoint, 180.0f);
        broadcast(Component.translatable("message.riftcharms.dungeon.floor_enter", index + 1,
                definition.floors().size()));

        if ("boss".equalsIgnoreCase(floor.type())) {
            spawnBoss(server, level, template);
        } else {
            spawnFloorMobs(level, floor, template);
            if (mobUuids.isEmpty()) {
                onFloorCleared(server);
            }
        }
    }

    private Vec3 point(int x0, int z0, Vec3 local) {
        if (local == null) {
            return new Vec3(x0 + 10.5, originY + 1.0, z0 + 10.5);
        }
        return new Vec3(x0 + local.x, originY + local.y, z0 + local.z);
    }

    private BlockPos blockPos(int x0, int z0, Vec3 local) {
        return new BlockPos(x0 + (int) Math.floor(local.x), originY, z0 + (int) Math.floor(local.z));
    }

    private BlockPos marker(int x0, int z0, Vec3 local, DungeonCatalog.RoomTemplate template, ServerLevel level) {
        BlockPos pos = blockPos(x0, z0, local);
        level.setBlockAndUpdate(pos, Blocks.LODESTONE.defaultBlockState());
        return pos;
    }

    private BlockPos marker(int x0, int z0, DungeonCatalog.RoomTemplate template, int localX, int localZ,
                            ServerLevel level) {
        BlockPos pos = new BlockPos(x0 + localX, originY, z0 + localZ);
        level.setBlockAndUpdate(pos, Blocks.LODESTONE.defaultBlockState());
        return pos;
    }

    /** 生成 4x5 黑曜石框架、2x3 自定义裂隙传送门方块（模型贴图复用原版地狱门）；返回门内左下角锚点。 */
    private BlockPos buildPortal(ServerLevel level, Vec3 point) {
        BlockPos anchor = new BlockPos((int) Math.floor(point.x), originY + 1, (int) Math.floor(point.z));
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = -1; dy <= 3; dy++) {
                boolean frame = dx == -1 || dx == 2 || dy == -1 || dy == 3;
                if (frame) {
                    level.setBlockAndUpdate(anchor.offset(dx, dy, 0), Blocks.OBSIDIAN.defaultBlockState());
                }
            }
        }
        for (int dx = 0; dx <= 1; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                level.setBlockAndUpdate(anchor.offset(dx, dy, 0),
                        ModDungeonBlocks.RIFT_PORTAL.get().defaultBlockState());
            }
        }
        return anchor;
    }

    private void removePortal(ServerLevel level, BlockPos anchor) {
        if (anchor == null) {
            return;
        }
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = -1; dy <= 3; dy++) {
                BlockPos pos = anchor.offset(dx, dy, 0);
                level.setBlockAndUpdate(pos, dy == -1 ? currentFloorState : Blocks.AIR.defaultBlockState());
            }
        }
    }

    private boolean inPortalColumn(BlockPos pos, BlockPos anchor) {
        return pos.getZ() == anchor.getZ()
                && pos.getX() >= anchor.getX() && pos.getX() <= anchor.getX() + 1
                && pos.getY() >= anchor.getY() && pos.getY() <= anchor.getY() + 2;
    }

    private void buildRoom(ServerLevel level, DungeonCatalog.RoomTemplate template, int x0, int z0) {
        int width = template.width();
        int depth = template.depth();
        int height = template.height();
        BlockState floorState = state(template.floorBlock(), Blocks.STONE_BRICKS.defaultBlockState());
        BlockState wallState = state(template.wallBlock(), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
        BlockState accentState = state(template.accentBlock(), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        BlockState lightState = state(template.lightBlock(), Blocks.SHROOMLIGHT.defaultBlockState());
        if (lightState.getBlock() instanceof LanternBlock) {
            // 禁止使用灯笼类光源：缺少支撑时会变成掉落物；统一回退为完整光源方块
            lightState = Blocks.SHROOMLIGHT.defaultBlockState();
        }
        for (int x = -1; x <= width; x++) {
            for (int z = -1; z <= depth; z++) {
                for (int y = 0; y <= height; y++) {
                    BlockPos pos = new BlockPos(x0 + x, originY + y, z0 + z);
                    BlockState target = Blocks.AIR.defaultBlockState();
                    boolean inside = x >= 0 && x < width && z >= 0 && z < depth;
                    boolean border = (x == 0 || x == width - 1 || z == 0 || z == depth - 1) && inside;
                    boolean lamp = (x - 2) % 4 == 0 && (z - 2) % 4 == 0;
                    if (y == 0 && inside) {
                        target = floorState;
                    } else if (border && y >= 1 && y <= 4) {
                        target = (x == 0 && z == 0 || x == width - 1 && z == 0 || x == 0 && z == depth - 1
                                || x == width - 1 && z == depth - 1 || (x == width / 2 && z == 0))
                                ? accentState : wallState;
                    } else if (y == height && inside) {
                        // 完整天花板作为支撑；光源方块嵌入天花板网格
                        target = lamp ? lightState : wallState;
                    }
                    level.setBlockAndUpdate(pos, target);
                }
            }
        }
        // 四角与中央立柱增强风格辨识度
        for (int[] corner : new int[][]{{2, 2}, {width - 3, 2}, {2, depth - 3}, {width - 3, depth - 3}}) {
            for (int y = 1; y <= 3; y++) {
                level.setBlockAndUpdate(new BlockPos(x0 + corner[0], originY + y, z0 + corner[1]), accentState);
            }
            level.setBlockAndUpdate(new BlockPos(x0 + corner[0], originY + 4, z0 + corner[1]), lightState);
        }
    }

    private static BlockState state(ResourceLocation blockId, BlockState fallback) {
        Block block = BuiltInRegistries.BLOCK.get(blockId);
        return block == null ? fallback : block.defaultBlockState();
    }

    // --------------------------------------------------------------------- 刷怪与清房

    private void spawnFloorMobs(ServerLevel level, DungeonCatalog.FloorDef floor,
                                DungeonCatalog.RoomTemplate template) {
        List<Vec3> points = template.spawnPoints();
        if (points.isEmpty()) {
            points = List.of(new Vec3(template.width() / 2.0 + 0.5, 1, template.depth() / 2.0 + 0.5));
        }
        int pointIndex = 0;
        int extra = partySize() - 1;
        for (DungeonCatalog.SpawnEntry spawn : floor.mobs()) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(spawn.entity());
            if (type == null) {
                continue;
            }
            int count = Math.max(1, spawn.count()) + extra;
            for (int i = 0; i < count; i++) {
                Entity entity = type.create(level);
                if (!(entity instanceof Mob mob)) {
                    continue;
                }
                Vec3 local = points.get(pointIndex % points.size());
                pointIndex++;
                double sx = originX + local.x + (random.nextDouble() - 0.5);
                double sz = originZ + local.z + (random.nextDouble() - 0.5);
                mob.moveTo(sx, originY + 1.0, sz, random.nextFloat() * 360.0f, 0.0f);
                scaleMob(mob, 1.0);
                equipMob(mob, floorIndex);
                mob.setPersistenceRequired();
                CompoundTag data = mob.getPersistentData();
                data.putUUID(KEY_SESSION, sessionId);
                data.putInt(KEY_FLOOR, floorIndex);
                level.addFreshEntity(mob);
                mobUuids.add(mob.getUUID());
            }
        }
    }

    private void scaleMob(Mob mob, double extraHealth) {
        var maxHealth = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            double scaled = Math.max(1.0, maxHealth.getBaseValue() * mobHealthScale() * extraHealth);
            maxHealth.setBaseValue(scaled);
            mob.setHealth((float) scaled);
        }
        var attack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null) {
            attack.setBaseValue(Math.max(1.0, attack.getBaseValue() * mobDamageScale()));
        }
    }

    private void equipMob(Mob mob, int floor) {
        ItemStack weapon = new ItemStack(floor <= 1 ? Items.STONE_SWORD : floor <= 3 ? Items.IRON_SWORD : Items.DIAMOND_SWORD);
        ItemStack chest = new ItemStack(floor <= 1 ? Items.LEATHER_CHESTPLATE : floor <= 3 ? Items.IRON_CHESTPLATE : Items.DIAMOND_CHESTPLATE);
        mob.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        mob.setItemSlot(EquipmentSlot.CHEST, chest);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            mob.setDropChance(slot, 0.0f);
        }
    }

    void onMobDeath(MinecraftServer server, UUID entityId, boolean boss) {
        if (finished) {
            return;
        }
        if (boss) {
            onBossDefeated(server);
            return;
        }
        mobUuids.remove(entityId);
        if (!floorCleared && mobUuids.isEmpty()) {
            onFloorCleared(server);
        }
    }

    private void onFloorCleared(MinecraftServer server) {
        if (floorCleared) {
            return;
        }
        floorCleared = true;
        dungeonClearReward(server);
        reviveAllDowned(server);
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        DungeonCatalog.FloorDef floor = definition.floors().get(floorIndex);
        if (level != null) {
            exitMarker = buildPortal(level, exitPoint);
            level.playSound(null, exitMarker, SoundEvents.PORTAL_TRIGGER, SoundSource.BLOCKS, 1.0f, 1.15f);
            if (floor.branch() && branchPortalPoint != null) {
                branchMarker = buildPortal(level, branchPortalPoint);
            }
        }
        if (floor.branch() && branchPortalPoint != null) {
            boolean hasBranch = !floor.branchRooms().isEmpty();
            broadcast(Component.translatable(hasBranch ? "message.riftcharms.dungeon.floor_cleared_branch"
                    : "message.riftcharms.dungeon.floor_cleared"));
        } else {
            broadcast(Component.translatable("message.riftcharms.dungeon.floor_cleared"));
        }
    }

    private void dungeonClearReward(MinecraftServer server) {
        DungeonCatalog.FloorDef floor = definition.floors().get(floorIndex);
        if (floor.expReward() > 0) {
            totalExp += (int) Math.round(floor.expReward() * difficulty.expMultiplier());
        }
    }

    // --------------------------------------------------------------------- 传送门交互

    void onPortalBlockUse(MinecraftServer server, ServerPlayer player, BlockPos pos) {
        if (finished || awaitingDeathExit || !members.contains(player.getUUID())) {
            return;
        }
        if (branchRoom) {
            if (pos.equals(branchAcceptMarker)) {
                openBranchTrial(server, player);
            } else if (pos.equals(branchLeaveMarker)) {
                leaveBranch(server);
            }
            return;
        }
        if (!floorCleared) {
            return;
        }
        if (pos.equals(exitMarker) || (exitMarker != null && inPortalColumn(pos, exitMarker))) {
            advanceFloor(server);
        } else if (pos.equals(branchMarker) || (branchMarker != null && inPortalColumn(pos, branchMarker))) {
            enterBranch(server);
        }
    }

    private void advanceFloor(MinecraftServer server) {
        if (branchRoom || !floorCleared) {
            return;
        }
        if (floorIndex + 1 >= definition.floors().size()) {
            finish(server, true, false);
            return;
        }
        loadFloor(server, floorIndex + 1, false);
    }

    private void enterBranch(MinecraftServer server) {
        if (branchRoom || branchUsedFloor == floorIndex || !definition.floors().get(floorIndex).branch()) {
            return;
        }
        DungeonCatalog.FloorDef floor = definition.floors().get(floorIndex);
        if (floor.branchRooms().isEmpty()) {
            return;
        }
        branchUsedFloor = floorIndex;
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (level != null && branchMarker != null) {
            removePortal(level, branchMarker);
        }
        branchMarker = null;
        loadFloor(server, floorIndex, true);
    }

    private void openBranchTrial(MinecraftServer server, ServerPlayer player) {
        if (!branchRoom || finished || awaitingDeathExit) {
            return;
        }
        if (branchDecisionPending.add(player.getUUID())) {
            DungeonNetwork.sendBranchTrial(player);
        }
    }

    void handleBranchTrialResponse(MinecraftServer server, ServerPlayer player, boolean accept) {
        if (!branchRoom || finished || awaitingDeathExit || !branchDecisionPending.remove(player.getUUID())) {
            return;
        }
        if (accept) {
            acceptBranchEvent(server, player);
        } else {
            leaveBranch(server);
        }
    }

    private void acceptBranchEvent(MinecraftServer server, ServerPlayer player) {
        // 负面与正面抉择：获得 1 个裂隙残晶，同时获得力量 I 与虚弱 I（本局，离开时清除）
        for (ServerPlayer member : onlineMembers(server)) {
            member.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 24000, 0));
            member.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 24000, 0));
            ItemStack shard = new ItemStack(ModDungeonItems.RIFT_SHARD.get(), 1);
            giveOrDrop(member, shard);
            member.displayClientMessage(Component.translatable("message.riftcharms.dungeon.branch_accepted"), false);
        }
        returnFromBranch(server);
    }

    private void leaveBranch(MinecraftServer server) {
        broadcast(Component.translatable("message.riftcharms.dungeon.branch_skipped"));
        returnFromBranch(server);
    }

    private void returnFromBranch(MinecraftServer server) {
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (level != null) {
            if (branchAcceptMarker != null) {
                level.setBlockAndUpdate(branchAcceptMarker, Blocks.AIR.defaultBlockState());
            }
            if (branchLeaveMarker != null) {
                level.setBlockAndUpdate(branchLeaveMarker, Blocks.AIR.defaultBlockState());
            }
        }
        branchAcceptMarker = null;
        branchLeaveMarker = null;
        branchDecisionPending.clear();
        branchRoom = false;
        floorCleared = true;
        portalHold.clear();
        if (mainEntryPoint != null) {
            teleportMembers(server, mainEntryPoint, 0.0f);
        }
    }

    // --------------------------------------------------------------------- Boss

    private void spawnBoss(MinecraftServer server, ServerLevel level, DungeonCatalog.RoomTemplate template) {
        DungeonCatalog.BossDef boss = DungeonCatalog.boss(definition.boss());
        if (boss == null) {
            broadcast(Component.translatable("message.riftcharms.dungeon.boss_missing"));
            onBossDefeated(server);
            return;
        }
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(boss.entity());
        if (type == null) {
            type = EntityType.RAVAGER;
        }
        Entity entity = type.create(level);
        if (!(entity instanceof Mob mob)) {
            broadcast(Component.translatable("message.riftcharms.dungeon.boss_missing"));
            onBossDefeated(server);
            return;
        }
        double cx = originX + template.width() / 2.0;
        double cz = originZ + template.depth() / 2.0;
        mob.moveTo(cx, originY + 1.0, cz, 0.0f, 0.0f);
        var maxHealth = mob.getAttribute(Attributes.MAX_HEALTH);
        double health = boss.maxHealth() * difficulty.mobHealth() * (1.0 + 0.6 * (partySize() - 1));
        if (maxHealth != null) {
            maxHealth.setBaseValue(health);
        }
        mob.setHealth((float) health);
        var attack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null) {
            attack.setBaseValue(boss.attackDamage() * difficulty.mobDamage() * (1.0 + 0.25 * (partySize() - 1)));
        }
        var armor = mob.getAttribute(Attributes.ARMOR);
        if (armor != null) {
            armor.setBaseValue(boss.armor());
        }
        var speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.setBaseValue(boss.speed());
        }
        mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_AXE));
        mob.setDropChance(EquipmentSlot.MAINHAND, 0.0f);
        mob.setPersistenceRequired();
        mob.setCustomName(Component.translatable(boss.nameKey()));
        mob.setCustomNameVisible(true);
        CompoundTag data = mob.getPersistentData();
        data.putUUID(KEY_SESSION, sessionId);
        data.putBoolean(KEY_BOSS, true);
        data.putInt(KEY_FLOOR, floorIndex);
        level.addFreshEntity(mob);
        bossUuid = mob.getUUID();
        if (bossBar == null) {
            bossBar = new ServerBossEvent(Component.translatable(boss.nameKey()), BossEvent.BossBarColor.RED,
                    BossEvent.BossBarOverlay.PROGRESS);
        }
        bossSkillIndex = 0;
        nextBossAttackTick = level.getGameTime() + 60;
        telegraphEndTick = 0;
        for (ServerPlayer member : onlineMembers(server)) {
            bossBar.addPlayer(member);
            bossPlayers.add(member.getUUID());
        }
        broadcast(Component.translatable("message.riftcharms.dungeon.boss_spawned"));
    }

    private void onBossDefeated(MinecraftServer server) {
        if (finished) {
            return;
        }
        removeBossBar(server);
        DungeonCatalog.FloorDef floor = definition.floors().get(floorIndex);
        if (floor.expReward() > 0) {
            totalExp += (int) Math.round(floor.expReward() * difficulty.expMultiplier());
        }
        totalExp += (int) Math.round(definition.completionExp() * difficulty.expMultiplier());
        floorCleared = true;
        reviveAllDowned(server);
        // 每人独立结算战利品：Boss 倒地当场入包并弹窗展示，不强制退出
        for (ServerPlayer member : onlineMembers(server)) {
            List<ItemStack> loot = rollBossLoot(member);
            for (ItemStack stack : loot) {
                giveOrDrop(member, stack);
            }
            if (!loot.isEmpty()) {
                DungeonNetwork.sendLootResult(member, loot);
            }
        }
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (level != null && exitPoint != null) {
            exitMarker = buildPortal(level, exitPoint);
            level.playSound(null, exitMarker, SoundEvents.PORTAL_TRIGGER, SoundSource.BLOCKS, 1.0f, 1.15f);
            bossExitDeadlineTick = level.getGameTime() + 1200;
            lastBossCountdownSecond = -1;
        }
        broadcast(Component.translatable("message.riftcharms.dungeon.boss_defeated"));
    }

    private void removeBossBar(MinecraftServer server) {
        if (bossBar != null) {
            for (UUID id : bossPlayers) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) {
                    bossBar.removePlayer(player);
                }
            }
            bossBar.removeAllPlayers();
            bossPlayers.clear();
            bossBar = null;
        }
    }

    private List<ItemStack> rollBossLoot(ServerPlayer player) {
        List<ItemStack> loot = new ArrayList<>();
        double luck = 0.0;
        var luckAttribute = player.getAttribute(Attributes.LUCK);
        if (luckAttribute != null) {
            luck = luckAttribute.getValue();
        }
        for (DungeonCatalog.LootEntry entry : definition.bossLoot()) {
            Item item = BuiltInRegistries.ITEM.get(entry.item());
            if (item == null || item == Items.AIR) {
                continue;
            }
            int min = Math.max(1, entry.min());
            int max = Math.max(min, entry.max());
            if (entry.guaranteed()) {
                int count = min + (max > min ? random.nextInt(max - min + 1) : 0);
                loot.add(new ItemStack(item, Math.max(1, (int) Math.round(count * difficulty.lootMultiplier()))));
                continue;
            }
            double chance = entry.chance() * difficulty.lootMultiplier();
            // 幸运与难度影响概率掉落
            chance *= 1.0 + 0.1 * Math.max(0.0, luck);
            chance = Math.max(0.0, Math.min(1.0, chance));
            if (random.nextDouble() < chance) {
                int count = min + (max > min ? random.nextInt(max - min + 1) : 0);
                loot.add(new ItemStack(item, count));
            }
        }
        return loot;
    }

    // --------------------------------------------------------------------- 每 tick 驱动

    void tick(MinecraftServer server) {
        if (finished || awaitingDeathExit) {
            return;
        }
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (level == null) {
            return;
        }
        long now = level.getGameTime();
        ensureFloorProgress(server, level);
        if (finished || awaitingDeathExit) {
            return;
        }
        tickDowned(server, now);
        tickPortals(server);
        if (finished) {
            return;
        }
        if ("boss".equalsIgnoreCase(definition.floors().get(floorIndex).type()) && !floorCleared) {
            tickBoss(server, level, now);
        } else if (floorCleared && bossExitDeadlineTick > 0) {
            long remaining = bossExitDeadlineTick - now;
            if (remaining <= 0) {
                finish(server, true, false);
                return;
            }
            long seconds = (remaining + 19) / 20;
            if (seconds != lastBossCountdownSecond) {
                lastBossCountdownSecond = seconds;
                for (ServerPlayer member : onlineMembers(server)) {
                    member.displayClientMessage(Component.translatable(
                            "message.riftcharms.dungeon.boss_exit_countdown", seconds), true);
                }
            }
        }
    }

    /** 兜底校验刷怪追踪与传送点：实际怪物已清空但事件漏掉时补触发清房，传送点被覆盖时补放。 */
    private void ensureFloorProgress(MinecraftServer server, ServerLevel level) {
        DungeonCatalog.FloorDef floor = definition.floors().get(floorIndex);
        boolean bossFloor = "boss".equalsIgnoreCase(floor.type());
        if (!branchRoom && !floorCleared && !bossFloor) {
            if (!mobUuids.isEmpty()) {
                var iterator = mobUuids.iterator();
                while (iterator.hasNext()) {
                    UUID id = iterator.next();
                    Entity entity = level.getEntity(id);
                    if (entity == null || !entity.isAlive()) {
                        iterator.remove();
                    }
                }
            }
            if (mobUuids.isEmpty()) {
                onFloorCleared(server);
            }
        }
        if (branchRoom || !floorCleared) {
            return;
        }
        if (exitPoint != null && (exitMarker == null
                || !level.getBlockState(exitMarker).is(ModDungeonBlocks.RIFT_PORTAL.get()))) {
            exitMarker = buildPortal(level, exitPoint);
        }
        if (floor.branch() && branchPortalPoint != null && branchUsedFloor != floorIndex
                && (branchMarker == null
                || !level.getBlockState(branchMarker).is(ModDungeonBlocks.RIFT_PORTAL.get()))) {
            branchMarker = buildPortal(level, branchPortalPoint);
        }
    }

    private void tickPortals(MinecraftServer server) {
        if (!floorCleared) {
            return;
        }
        for (ServerPlayer player : onlineMembers(server)) {
            if (downed.containsKey(player.getUUID())) {
                continue;
            }
            Vec3 pos = player.position();
            BlockPos playerBlock = player.blockPosition();
            boolean nearExit = !branchRoom && exitMarker != null && inPortalColumn(playerBlock, exitMarker);
            boolean nearBranch = !branchRoom && branchMarker != null && inPortalColumn(playerBlock, branchMarker);
            boolean nearAccept = branchRoom && branchAcceptMarker != null && nearMarker(pos, branchAcceptMarker);
            boolean nearLeave = branchRoom && branchLeaveMarker != null && nearMarker(pos, branchLeaveMarker);
            if (!(nearExit || nearBranch || nearAccept || nearLeave)) {
                portalHold.remove(player.getUUID());
                continue;
            }
            int hold = portalHold.getOrDefault(player.getUUID(), 0) + 1;
            portalHold.put(player.getUUID(), hold);
            if (hold >= 12) {
                portalHold.remove(player.getUUID());
                if (nearAccept) {
                    openBranchTrial(server, player);
                } else if (nearLeave) {
                    leaveBranch(server);
                } else if (nearBranch) {
                    enterBranch(server);
                } else if (nearExit && !branchRoom) {
                    advanceFloor(server);
                }
            }
        }
    }

    private boolean nearMarker(Vec3 pos, BlockPos marker) {
        return Math.abs(pos.x - (marker.getX() + 0.5)) < 0.8
                && Math.abs(pos.z - (marker.getZ() + 0.5)) < 0.8
                && Math.abs(pos.y - (marker.getY() + 1.0)) < 1.5;
    }

    private void tickBoss(MinecraftServer server, ServerLevel level, long now) {
        if (bossUuid == null) {
            return;
        }
        Entity entity = level.getEntity(bossUuid);
        if (!(entity instanceof Mob boss) || !boss.isAlive()) {
            return;
        }
        if (bossBar != null) {
            bossBar.setProgress(Math.max(0.0f, Math.min(1.0f, boss.getHealth() / boss.getMaxHealth())));
        }
        DungeonCatalog.BossDef def = DungeonCatalog.boss(definition.boss());
        if (def == null || def.skills().isEmpty()) {
            return;
        }
        if (telegraphEndTick > 0) {
            spawnTelegraphParticles(level, boss);
            if (now >= telegraphEndTick) {
                resolveBossSkill(server, level, boss);
                telegraphEndTick = 0;
                activeSkill = null;
            }
            return;
        }
        if (now < nextBossAttackTick) {
            return;
        }
        activeSkill = def.skills().get(bossSkillIndex % def.skills().size());
        bossSkillIndex++;
        List<ServerPlayer> targets = aliveMembers(server);
        if (targets.isEmpty()) {
            return;
        }
        ServerPlayer target = targets.get(random.nextInt(targets.size()));
        telegraphCenter = new Vec3(target.getX(), target.getY(), target.getZ());
        Vec3 toTarget = new Vec3(target.getX() - boss.getX(), 0, target.getZ() - boss.getZ());
        telegraphDir = toTarget.lengthSqr() < 1.0e-4 ? new Vec3(0, 0, 1) : toTarget.normalize();
        telegraphEndTick = now + Math.max(5, activeSkill.telegraphTicks());
        nextBossAttackTick = now + Math.max(activeSkill.telegraphTicks() + 10, activeSkill.cooldownTicks());
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.BLAZE_SHOOT,
                SoundSource.HOSTILE, 1.0f, 0.8f);
        int telegraphTicks = Math.max(5, activeSkill.telegraphTicks());
        for (ServerPlayer member : onlineMembers(server)) {
            DungeonNetwork.sendBossTelegraph(member, activeSkill.type(), telegraphCenter.x, originY + 1.04,
                    telegraphCenter.z, (float) telegraphDir.x, (float) telegraphDir.z,
                    (float) activeSkill.radius(), (float) activeSkill.length(),
                    (float) activeSkill.angleDegrees(), telegraphTicks);
        }
    }

    private void spawnTelegraphParticles(ServerLevel level, Mob boss) {
        if (activeSkill == null) {
            return;
        }
        double cx = telegraphCenter.x;
        double cy = originY + 1.05;
        double cz = telegraphCenter.z;
        switch (activeSkill.type().toLowerCase()) {
            case "circle" -> {
                int points = 36;
                for (int i = 0; i < points; i++) {
                    double angle = Math.PI * 2 * i / points;
                    level.sendParticles(RANGE_DUST, cx + Math.cos(angle) * activeSkill.radius(), cy,
                            cz + Math.sin(angle) * activeSkill.radius(), 1, 0, 0, 0, 0);
                }
                level.sendParticles(RANGE_DUST, cx, cy, cz, 1, 0, 0, 0, 0);
            }
            case "cone" -> {
                double half = Math.toRadians(activeSkill.angleDegrees() / 2.0);
                double baseAngle = Math.atan2(telegraphDir.z, telegraphDir.x);
                for (double t = 0.2; t <= 1.0; t += 0.2) {
                    double radius = activeSkill.radius() * t;
                    for (int side = -1; side <= 1; side += 2) {
                        double angle = baseAngle + half * side;
                        level.sendParticles(RANGE_DUST, cx + Math.cos(angle) * radius, cy,
                                cz + Math.sin(angle) * radius, 1, 0, 0, 0, 0);
                    }
                }
                for (int i = 1; i <= 8; i++) {
                    double angle = baseAngle - half + (half * 2) * i / 8.0;
                    level.sendParticles(RANGE_DUST, cx + Math.cos(angle) * activeSkill.radius(), cy,
                            cz + Math.sin(angle) * activeSkill.radius(), 1, 0, 0, 0, 0);
                }
            }
            case "line" -> {
                Vec3 perpendicular = new Vec3(-telegraphDir.z, 0, telegraphDir.x);
                double width = activeSkill.radius();
                double length = activeSkill.length();
                for (double t = 0; t <= length; t += 0.8) {
                    Vec3 node = telegraphCenter.add(telegraphDir.scale(t));
                    for (int side = -1; side <= 1; side += 2) {
                        level.sendParticles(RANGE_DUST, node.x + perpendicular.x * width * side, cy,
                                node.z + perpendicular.z * width * side, 1, 0, 0, 0, 0);
                    }
                }
            }
            default -> {
            }
        }
    }

    private void resolveBossSkill(MinecraftServer server, ServerLevel level, Mob boss) {
        if (activeSkill == null) {
            return;
        }
        double damage = activeSkill.damage() * difficulty.mobDamage() * (1.0 + 0.25 * (partySize() - 1));
        for (ServerPlayer player : aliveMembers(server)) {
            Vec3 p = new Vec3(player.getX(), originY + 1, player.getZ());
            if (!inSkillArea(activeSkill, p)) {
                continue;
            }
            // 统一规则门控：若玩家规则禁用类效果存在仍照常结算，但伤害统一走原版伤害来源
            player.hurt(player.damageSources().magic(), (float) damage);
        }
        level.playSound(null, telegraphCenter.x, originY, telegraphCenter.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    private boolean inSkillArea(DungeonCatalog.BossSkill skill, Vec3 p) {
        Vec3 flat = new Vec3(p.x - telegraphCenter.x, 0, p.z - telegraphCenter.z);
        switch (skill.type().toLowerCase()) {
            case "circle":
                return flat.length() <= skill.radius();
            case "cone": {
                double len = flat.length();
                if (len > skill.radius() || len < 1.0e-4) {
                    return len < 1.0e-4;
                }
                double dot = flat.normalize().dot(telegraphDir);
                return dot >= Math.cos(Math.toRadians(skill.angleDegrees() / 2.0));
            }
            case "line": {
                double forward = flat.dot(telegraphDir);
                if (forward < 0 || forward > skill.length()) {
                    return false;
                }
                Vec3 perpendicular = new Vec3(-telegraphDir.z, 0, telegraphDir.x);
                return Math.abs(flat.dot(perpendicular)) <= skill.radius();
            }
            default:
                return false;
        }
    }

    // --------------------------------------------------------------------- 倒地与复活

    void onPlayerDeath(MinecraftServer server, ServerPlayer player) {
        if (finished || awaitingDeathExit || !members.contains(player.getUUID())) {
            return;
        }
        if (downed.containsKey(player.getUUID())) {
            return;
        }
        deaths.merge(player.getUUID(), 1, Integer::sum);
        downed.put(player.getUUID(), new DownedState(player.gameMode.getGameModeForPlayer(),
                player.isInvulnerable(), player.position(), player.getYRot(), player.getXRot()));
        reviveChannels.remove(player.getUUID());
        player.setInvulnerable(true);
        player.setHealth(1.0f);
        player.setGameMode(GameType.SPECTATOR);
        if (aliveMembers(server).isEmpty()) {
            broadcast(Component.translatable("message.riftcharms.dungeon.member_downed", player.getDisplayName()));
            finish(server, false, true);
            return;
        }
        player.displayClientMessage(Component.translatable("message.riftcharms.dungeon.downed"), false);
        broadcast(Component.translatable("message.riftcharms.dungeon.member_downed", player.getDisplayName()));
    }

    private void tickDowned(MinecraftServer server, long now) {
        if (downed.isEmpty()) {
            reviveChannels.clear();
            return;
        }
        boolean changed = false;
        for (UUID id : new ArrayList<>(downed.keySet())) {
            DownedState state = downed.get(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                downed.remove(id);
                reviveChannels.remove(id);
                members.remove(id);
                changed = true;
                continue;
            }
            if (floorCleared) {
                reviveChannels.remove(id);
                revivePlayer(server, player);
                changed = true;
                continue;
            }
            // 队友靠近 3 格并按住潜行且不移动，交互读条满 8 秒（160 tick）救起；不交互则等待清房
            ServerPlayer helper = findReviveHelper(server, player, state);
            if (helper == null) {
                reviveChannels.remove(id);
                continue;
            }
            ReviveChannel channel = reviveChannels.get(id);
            boolean sameHelper = channel != null && channel.helperId().equals(helper.getUUID())
                    && helper.position().distanceToSqr(channel.lastPos()) <= 0.0025;
            int ticks = sameHelper ? channel.ticks() + 1 : 1;
            if (ticks >= 160) {
                reviveChannels.remove(id);
                revivePlayer(server, player);
                changed = true;
                continue;
            }
            reviveChannels.put(id, new ReviveChannel(helper.getUUID(), ticks, helper.position()));
            if (ticks == 1 || ticks % 10 == 0) {
                int percent = ticks * 100 / 160;
                Component progress = Component.translatable("message.riftcharms.dungeon.revive_progress",
                        player.getDisplayName(), percent);
                helper.displayClientMessage(progress, true);
                player.displayClientMessage(progress, true);
            }
        }
        if (changed && !finished && aliveMembers(server).isEmpty() && !downed.isEmpty()) {
            finish(server, false, true);
        }
    }

    private ServerPlayer findReviveHelper(MinecraftServer server, ServerPlayer downedPlayer, DownedState state) {
        ServerLevel rift = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (rift == null) {
            return null;
        }
        ServerPlayer best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ServerPlayer other : aliveMembers(server)) {
            if (other.getUUID().equals(downedPlayer.getUUID()) || other.level() != rift) {
                continue;
            }
            if (!other.isCrouching() || other.isSpectator()) {
                continue;
            }
            double distance = other.distanceToSqr(state.position());
            if (distance <= 9.0 && distance < bestDistance) {
                best = other;
                bestDistance = distance;
            }
        }
        return best;
    }

    private void revivePlayer(MinecraftServer server, ServerPlayer player) {
        DownedState state = downed.remove(player.getUUID());
        reviveChannels.remove(player.getUUID());
        if (state == null) {
            return;
        }
        player.setInvulnerable(state.wasInvulnerable());
        player.setGameMode(state.originalGameMode() == null ? GameType.SURVIVAL : state.originalGameMode());
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (level != null) {
            Vec3 pos = state.position();
            player.teleportTo(level, pos.x, pos.y, pos.z, state.yaw(), state.pitch());
        }
        player.setHealth(Math.max(4.0f, player.getMaxHealth() * 0.3f));
        player.clearFire();
        player.displayClientMessage(Component.translatable("message.riftcharms.dungeon.revived"), false);
    }

    private void reviveAllDowned(MinecraftServer server) {
        for (UUID id : new ArrayList<>(downed.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                revivePlayer(server, player);
            }
        }
        reviveChannels.clear();
    }

    // --------------------------------------------------------------------- 结算与退出

    void abandon(MinecraftServer server) {
        if (finished || awaitingDeathExit) {
            return;
        }
        // 主动放弃按死亡处理
        for (UUID id : members) {
            deaths.merge(id, 1, Integer::sum);
        }
        beginDeathSettlement(server);
    }

    void onLogout(MinecraftServer server, ServerPlayer player) {
        UUID playerId = player.getUUID();
        DownedState state = downed.remove(playerId);
        if (state != null) {
            player.setInvulnerable(state.wasInvulnerable());
            player.setGameMode(state.originalGameMode() == null ? GameType.SURVIVAL : state.originalGameMode());
        } else {
            Boolean wasInvulnerable = settlementInvulnerable.remove(playerId);
            if (wasInvulnerable != null) {
                player.setInvulnerable(wasInvulnerable);
            }
        }
        pendingSettlement.remove(playerId);
        members.remove(playerId);
        portalHold.remove(playerId);
        if (members.isEmpty()) {
            removeBossBar(server);
            finished = true;
            DungeonManager.unregister(this);
        } else if (awaitingDeathExit) {
            boolean anyPending = false;
            for (UUID id : members) {
                if (pendingSettlement.containsKey(id)) {
                    anyPending = true;
                    break;
                }
            }
            if (!anyPending) {
                finished = true;
                DungeonManager.unregister(this);
            }
        } else if (aliveMembers(server).isEmpty() && !downed.isEmpty()) {
            beginDeathSettlement(server);
        }
    }

    void finish(MinecraftServer server, boolean cleared, boolean deathExit) {
        if (finished) {
            return;
        }
        if (deathExit && !cleared) {
            beginDeathSettlement(server);
            return;
        }
        finished = true;
        removeBossBar(server);
        reviveAllDowned(server);
        List<ServerPlayer> membersOnline = onlineMembers(server);
        int baseExp = totalExp;
        PlayerProgressData progress = PlayerProgressData.get(server);
        for (ServerPlayer player : membersOnline) {
            int d = Math.min(4, deaths.getOrDefault(player.getUUID(), 0));
            double factor = 1.0 - 0.05 * d;
            int exp = cleared || baseExp > 0 ? (int) Math.round(baseExp * factor) : 0;
            if (exp > 0) {
                int levels = progress.addRiftExp(player.getUUID(), exp);
                player.displayClientMessage(Component.translatable("message.riftcharms.dungeon.exp_gained",
                        exp, d), false);
                if (levels > 0) {
                    player.displayClientMessage(Component.translatable("message.riftcharms.dungeon.level_up",
                            progress.getRiftLevel(player.getUUID())), false);
                }
            }
            clearBranchEffects(player);
            if (!cleared || deathExit) {
                applyDeathPenalty(player);
            }
            teleportOut(server, player);
        }
        DungeonManager.unregister(this);
    }

    /** 死亡/团灭/主动放弃：先停留并弹出结算界面，玩家点击退出后才结算经验、施加惩罚并传回。 */
    private void beginDeathSettlement(MinecraftServer server) {
        if (finished || awaitingDeathExit) {
            return;
        }
        awaitingDeathExit = true;
        removeBossBar(server);
        branchDecisionPending.clear();
        portalHold.clear();
        telegraphEndTick = 0;
        activeSkill = null;
        List<ServerPlayer> online = onlineMembers(server);
        if (online.isEmpty()) {
            finished = true;
            pendingSettlement.clear();
            settlementInvulnerable.clear();
            DungeonManager.unregister(this);
            return;
        }
        for (ServerPlayer player : online) {
            UUID id = player.getUUID();
            int deathCount = deaths.getOrDefault(id, 0);
            int cappedDeaths = Math.min(4, deathCount);
            int penaltyPercent = cappedDeaths * 5;
            int exp = totalExp > 0 ? (int) Math.round(totalExp * (1.0 - 0.05 * cappedDeaths)) : 0;
            pendingSettlement.put(id, new PendingSettlement(exp, deathCount, penaltyPercent));
            if (!downed.containsKey(id)) {
                settlementInvulnerable.put(id, player.isInvulnerable());
                player.setInvulnerable(true);
            }
            DungeonNetwork.sendDeathSettlement(player, exp, deathCount, penaltyPercent);
        }
    }

    void confirmDeathExit(MinecraftServer server, ServerPlayer player) {
        UUID id = player.getUUID();
        if (!awaitingDeathExit || finished || !members.contains(id)) {
            return;
        }
        PendingSettlement settlement = pendingSettlement.remove(id);
        if (settlement == null) {
            return;
        }
        DownedState state = downed.remove(id);
        reviveChannels.remove(id);
        if (state != null) {
            player.setInvulnerable(state.wasInvulnerable());
            player.setGameMode(state.originalGameMode() == null ? GameType.SURVIVAL : state.originalGameMode());
        } else {
            Boolean wasInvulnerable = settlementInvulnerable.remove(id);
            if (wasInvulnerable != null) {
                player.setInvulnerable(wasInvulnerable);
            }
        }
        clearBranchEffects(player);
        if (settlement.exp() > 0) {
            PlayerProgressData progress = PlayerProgressData.get(server);
            int levels = progress.addRiftExp(id, settlement.exp());
            if (levels > 0) {
                player.displayClientMessage(Component.translatable("message.riftcharms.dungeon.level_up",
                        progress.getRiftLevel(id)), false);
            }
        }
        applyDeathPenalty(player);
        teleportOut(server, player);
        members.remove(id);
        portalHold.remove(id);
        settlementInvulnerable.remove(id);
        DungeonManager.unregisterPlayer(this, id);
        if (members.isEmpty()) {
            finished = true;
            pendingSettlement.clear();
            DungeonManager.unregister(this);
        }
    }

    private void applyDeathPenalty(ServerPlayer player) {
        // 装备当前耐久减半（至少保留 1 点）
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                halveDurability(stack);
            }
        }
        for (ItemStack stack : player.getInventory().armor) {
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                halveDurability(stack);
            }
        }
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty() && offhand.isDamageableItem()) {
            halveDurability(offhand);
        }
        player.setHealth(3 + random.nextInt(3));
        FoodData food = player.getFoodData();
        food.setFoodLevel(3 + random.nextInt(3));
        food.setSaturation(Math.min(food.getFoodLevel(), 3 + random.nextInt(3)));
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 1200, 0));
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1200, 0));
    }

    private static void halveDurability(ItemStack stack) {
        int max = stack.getMaxDamage();
        if (max <= 0) {
            return;
        }
        int remaining = Math.max(0, max - stack.getDamageValue());
        int nextRemaining = Math.max(1, remaining / 2);
        stack.setDamageValue(Math.max(0, max - nextRemaining));
    }

    void removeMember(MinecraftServer server, UUID playerId) {
        members.remove(playerId);
        portalHold.remove(playerId);
        DownedState state = downed.remove(playerId);
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player != null && state != null) {
            player.setInvulnerable(state.wasInvulnerable());
            player.setGameMode(state.originalGameMode() == null ? GameType.SURVIVAL : state.originalGameMode());
            teleportOut(server, player);
        } else if (player != null) {
            GameType original = entryGameModes.remove(playerId);
            exitPoints.remove(playerId);
            if (original != null) {
                player.setGameMode(original);
            }
        }
        if (members.isEmpty()) {
            removeBossBar(server);
            finished = true;
            DungeonManager.unregister(this);
        }
    }

    private void clearBranchEffects(ServerPlayer player) {
        player.removeEffect(MobEffects.DAMAGE_BOOST);
        player.removeEffect(MobEffects.WEAKNESS);
    }

    private void teleportOut(MinecraftServer server, ServerPlayer player) {
        GameType original = entryGameModes.remove(player.getUUID());
        if (original != null) {
            player.setGameMode(original);
        }
        ExitPoint exit = exitPoints.remove(player.getUUID());
        if (exit != null) {
            ServerLevel target = server.getLevel(exit.dimension());
            if (target == null) {
                target = server.overworld();
            }
            player.teleportTo(target, exit.x(), exit.y(), exit.z(), exit.yaw(), exit.pitch());
            return;
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5,
                overworld.getSharedSpawnAngle(), 0.0f);
    }

    private void teleportMembers(MinecraftServer server, Vec3 target, float yRot) {
        ServerLevel level = server.getLevel(DungeonManager.RIFT_DIMENSION);
        if (level == null) {
            return;
        }
        for (ServerPlayer player : onlineMembers(server)) {
            player.teleportTo(level, target.x, target.y, target.z, yRot, 0.0f);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
        }
    }

    private List<ServerPlayer> onlineMembers(MinecraftServer server) {
        List<ServerPlayer> result = new ArrayList<>();
        for (UUID id : members) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                result.add(player);
            }
        }
        return result;
    }

    private List<ServerPlayer> aliveMembers(MinecraftServer server) {
        List<ServerPlayer> result = new ArrayList<>();
        for (ServerPlayer player : onlineMembers(server)) {
            if (!downed.containsKey(player.getUUID())) {
                result.add(player);
            }
        }
        return result;
    }

    private void broadcast(Component message) {
        for (ServerPlayer player : onlineMembersIfAny()) {
            player.displayClientMessage(message, false);
        }
    }

    private List<ServerPlayer> onlineMembersIfAny() {
        List<ServerPlayer> result = new ArrayList<>();
        if (DungeonManager.server() != null) {
            result.addAll(onlineMembers(DungeonManager.server()));
        }
        return result;
    }

    static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        player.inventoryMenu.broadcastChanges();
    }
}
