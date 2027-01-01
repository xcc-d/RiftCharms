package com.xcc.riftcharms.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.dungeon.DungeonManager;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** 地牢与等级/天赋调试命令（权限等级 2）：dungeon start/leave、level get/add/set、talent reset/grant。 */
final class DungeonCommands {

    private DungeonCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("dungeon")
                .then(Commands.literal("exit")
                        .executes(context -> leave(context.getSource())))
                .then(Commands.literal("leave")
                        .executes(context -> leave(context.getSource())))
                .then(Commands.literal("start")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> start(context.getSource(), "normal"))
                        .then(Commands.argument("difficulty", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        List.of("easy", "normal", "hard"), builder))
                                .executes(context -> start(context.getSource(),
                                        StringArgumentType.getString(context, "difficulty")))));
    }

    /** 玩家级主动退出入口：任意玩家可用，仅作用于自己；按主动放弃处理（按死亡结算并弹出确认界面）。 */
    static LiteralArgumentBuilder<CommandSourceStack> leaveNode() {
        return Commands.literal("leave")
                .executes(context -> leave(context.getSource()));
    }

    private static int leave(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("command.riftcharms.player_only"));
            return 0;
        }
        if (!DungeonManager.isInDungeon(player)) {
            source.sendFailure(Component.translatable("command.riftcharms.dungeon.not_in"));
            return 0;
        }
        MinecraftServer server = source.getServer();
        DungeonManager.abandon(server, player);
        source.sendSuccess(() -> Component.translatable("command.riftcharms.dungeon.left"), false);
        return 1;
    }

    static LiteralArgumentBuilder<CommandSourceStack> levelNode() {
        return Commands.literal("level")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("get")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> {
                                    ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                    PlayerProgressData data = PlayerProgressData.get(context.getSource().getServer());
                                    int level = data.getRiftLevel(target.getUUID());
                                    int exp = data.getRiftExp(target.getUUID());
                                    int points = data.getTalentPoints(target.getUUID());
                                    context.getSource().sendSuccess(() -> Component.literal(
                                            "Lv." + level + " exp=" + exp + " talentPoints=" + points), false);
                                    return 1;
                                })))
                .then(Commands.literal("set")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 999))
                                        .executes(context -> {
                                            ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                            int level = IntegerArgumentType.getInteger(context, "level");
                                            PlayerProgressData data = PlayerProgressData.get(context.getSource().getServer());
                                            data.setRiftLevel(target.getUUID(), level);
                                            ThresholdEffectManager.reconcile(target);
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "level=" + data.getRiftLevel(target.getUUID())), false);
                                            return 1;
                                        }))))
                .then(Commands.literal("add")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100000))
                                        .executes(context -> {
                                            ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                            int amount = IntegerArgumentType.getInteger(context, "amount");
                                            PlayerProgressData data = PlayerProgressData.get(context.getSource().getServer());
                                            int levels = data.addRiftExp(target.getUUID(), amount);
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "exp+" + amount + " levels+" + levels), false);
                                            return 1;
                                        }))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> talentNode() {
        return Commands.literal("talent")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("reset")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> {
                                    ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                    PlayerProgressData data = PlayerProgressData.get(context.getSource().getServer());
                                    int refunded = data.resetTalents(target.getUUID());
                                    ThresholdEffectManager.reconcile(target);
                                    context.getSource().sendSuccess(() -> Component.literal(
                                            "talent reset, refunded=" + refunded), false);
                                    return 1;
                                })))
                .then(Commands.literal("grant")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("points", IntegerArgumentType.integer(1, 999))
                                        .executes(context -> {
                                            ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                            int points = IntegerArgumentType.getInteger(context, "points");
                                            PlayerProgressData data = PlayerProgressData.get(context.getSource().getServer());
                                            data.addTalentPoints(target.getUUID(), points);
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "talentPoints=" + data.getTalentPoints(target.getUUID())), false);
                                            return 1;
                                        }))));
    }

    private static int start(CommandSourceStack source, String difficulty) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("command.riftcharms.player_only"));
            return 0;
        }
        boolean started = DungeonManager.startDungeonDebug(source.getServer(), player, difficulty);
        if (started) {
            source.sendSuccess(() -> Component.translatable("command.riftcharms.dungeon.started", difficulty), false);
            return 1;
        }
        return 0;
    }
}
