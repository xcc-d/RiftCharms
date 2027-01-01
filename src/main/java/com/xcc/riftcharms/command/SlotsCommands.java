package com.xcc.riftcharms.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.xcc.riftcharms.affix.ActiveSkillSelection;
import com.xcc.riftcharms.affix.PassiveSelection;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.curio.CharmSlots;
import com.xcc.riftcharms.tag.TagTracker;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/**
 * 栏位上限调试命令（管理级，权限等级 2）：被动栏位、主动按键位、裂隙饰品栏位上限 ±n / 设置 / 重置。
 *
 * <ul>
 *   <li>被动/主动栏位：加值持久化在 {@link PlayerProgressData}，上限夹在 0..占位上限；缩减时从末尾自动卸下超出的技能。</li>
 *   <li>裂隙饰品栏位：通过 Curios 的 growSlotType / shrinkSlotType 调整；缩减时若待移除栏位仍佩戴饰品则拒绝，避免丢失物品。</li>
 * </ul>
 */
final class SlotsCommands {

    /** 调试允许的裂隙饰品栏位上限（允许超过设计占位上限 7，仅作安全护栏）。 */
    private static final int MAX_DEBUG_CHARM_SLOTS = 16;

    private SlotsCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("slots")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("passive")
                        .then(Commands.literal("add")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-100, 100))
                                                .executes(context -> changeSkillSlots(context, true, 0)))))
                        .then(Commands.literal("set")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                                                .executes(context -> changeSkillSlots(context, true, 1)))))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> changeSkillSlots(context, true, 2)))))
                .then(Commands.literal("active")
                        .then(Commands.literal("add")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-100, 100))
                                                .executes(context -> changeSkillSlots(context, false, 0)))))
                        .then(Commands.literal("set")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                                                .executes(context -> changeSkillSlots(context, false, 1)))))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> changeSkillSlots(context, false, 2)))))
                .then(Commands.literal("charm")
                        .then(Commands.literal("add")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-100, 100))
                                                .executes(context -> changeCharmSlots(context, 0)))))
                        .then(Commands.literal("set")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("value", IntegerArgumentType.integer(1, MAX_DEBUG_CHARM_SLOTS))
                                                .executes(context -> changeCharmSlots(context, 1)))))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> changeCharmSlots(context, 2)))));
    }

    private static int changeSkillSlots(CommandContext<CommandSourceStack> context, boolean passiveKind, int mode)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        int initial = passiveKind ? PassiveSelection.INITIAL_SLOTS : ActiveSkillSelection.INITIAL_SLOTS;
        int max = passiveKind ? PassiveSelection.MAX_SLOTS : ActiveSkillSelection.MAX_SLOTS;
        int oldLimit = passiveKind ? PassiveSelection.slotLimit(player) : ActiveSkillSelection.slotLimit(player);
        int requested;
        if (mode == 0) {
            requested = oldLimit + IntegerArgumentType.getInteger(context, "amount");
        } else if (mode == 1) {
            requested = IntegerArgumentType.getInteger(context, "value");
        } else {
            requested = initial;
        }
        int newLimit = Math.max(0, Math.min(max, requested));
        PlayerProgressData data = PlayerProgressData.get(server);
        if (passiveKind) {
            data.setPassiveSlotBonus(player.getUUID(), newLimit - initial);
        } else {
            data.setActiveSlotBonus(player.getUUID(), newLimit - initial);
        }
        List<ResourceLocation> removed = passiveKind
                ? PassiveSelection.trimToSlotLimit(player)
                : ActiveSkillSelection.trimToSlotLimit(player);
        if (!removed.isEmpty()) {
            List<Component> names = new ArrayList<>();
            for (ResourceLocation id : removed) {
                names.add(CommandSupport.skillName(id));
            }
            context.getSource().sendSuccess(() -> Component.translatable(
                    "command.riftcharms.slots.auto_unequipped", CommandSupport.joinNames(names)), false);
        }
        Component kind = Component.translatable(passiveKind
                ? "command.riftcharms.kind.passive" : "command.riftcharms.kind.active");
        context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.slots.updated",
                kind, oldLimit, newLimit), false);
        return 1;
    }

    private static int changeCharmSlots(CommandContext<CommandSourceStack> context, int mode)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        Optional<ICuriosItemHandler> inventoryOptional = CuriosApi.getCuriosInventory(player).resolve();
        if (inventoryOptional.isEmpty()) {
            context.getSource().sendFailure(Component.translatable("command.riftcharms.slots.charm_missing"));
            return 0;
        }
        ICuriosItemHandler inventory = inventoryOptional.get();
        Optional<ICurioStacksHandler> handlerOptional = inventory.getStacksHandler(CharmSlots.RIFT_CHARM);
        if (handlerOptional.isEmpty()) {
            context.getSource().sendFailure(Component.translatable("command.riftcharms.slots.charm_missing"));
            return 0;
        }
        ICurioStacksHandler handler = handlerOptional.get();
        int current = handler.getSlots();
        int requested;
        if (mode == 0) {
            requested = current + IntegerArgumentType.getInteger(context, "amount");
        } else if (mode == 1) {
            requested = IntegerArgumentType.getInteger(context, "value");
        } else {
            requested = CharmSlots.RIFT_CHARM_SIZE;
        }
        int target = Math.max(1, Math.min(MAX_DEBUG_CHARM_SLOTS, requested));
        if (target == current) {
            Component kind = Component.translatable("command.riftcharms.kind.charm");
            context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.slots.updated",
                    kind, current, target), false);
            return 1;
        }
        if (target < current) {
            IDynamicStackHandler stacks = handler.getStacks();
            int occupied = 0;
            for (int slot = target; slot < current; slot++) {
                if (!stacks.getStackInSlot(slot).isEmpty()) {
                    occupied++;
                }
            }
            if (occupied > 0) {
                context.getSource().sendFailure(Component.translatable("command.riftcharms.slots.charm_busy",
                        occupied));
                return 0;
            }
            inventory.shrinkSlotType(CharmSlots.RIFT_CHARM, current - target);
        } else {
            inventory.growSlotType(CharmSlots.RIFT_CHARM, target - current);
        }
        TagTracker.recalculate(player);
        ThresholdEffectManager.reconcile(player);
        Component kind = Component.translatable("command.riftcharms.kind.charm");
        context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.slots.updated",
                kind, current, target), false);
        return 1;
    }
}
