package com.xcc.riftcharms.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.xcc.riftcharms.affix.ActiveSkillSelection;
import com.xcc.riftcharms.affix.PassiveSelection;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.ProficiencyManager;
import com.xcc.riftcharms.affix.ProficiencyTables;
import com.xcc.riftcharms.data.ProficiencyTable;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 专精调试命令（管理级，权限等级 2）：直接加减/设置行为专精点数或等级，用于快速验证解锁与技能效果。
 *
 * <p>点数自动夹在 0..满级阈值；修改后统一清理失效装配并重算统一效果运行时。
 */
final class ProficiencyCommands {

    private static final int MAX_AMOUNT = 100_000;

    private ProficiencyCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("proficiency")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("get")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> {
                                    ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                    ProficiencyTables.tables().entrySet().stream()
                                            .sorted(java.util.Map.Entry.comparingByKey())
                                            .forEach(entry -> sendLine(context.getSource(), player, entry.getKey(),
                                                    entry.getValue()));
                                    return 1;
                                })
                                .then(trackArg()
                                        .executes(context -> {
                                            ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                            ResourceLocation trackId = ResourceLocationArgument.getId(context, "track");
                                            ProficiencyTable table = ProficiencyTables.get(trackId);
                                            if (table == null) {
                                                context.getSource().sendFailure(Component.translatable(
                                                        "command.riftcharms.unknown_track", trackId.toString()));
                                                return 0;
                                            }
                                            sendLine(context.getSource(), player, trackId, table);
                                            return 1;
                                        }))))
                .then(Commands.literal("add")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(trackArg()
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-MAX_AMOUNT, MAX_AMOUNT))
                                                .executes(ProficiencyCommands::add)))))
                .then(Commands.literal("set")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(trackArg()
                                        .then(Commands.argument("level", IntegerArgumentType.integer(0, 100))
                                                .executes(ProficiencyCommands::setLevel)))))
                .then(Commands.literal("reset")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> reset(context, null))
                                .then(trackArg().executes(context -> reset(context,
                                        ResourceLocationArgument.getId(context, "track"))))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> trackArg() {
        return Commands.argument("track", ResourceLocationArgument.id()).suggests((context, builder) ->
                CommandSupport.suggestIds(builder, ProficiencyTables.tables().keySet()));
    }

    private static int add(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation trackId = ResourceLocationArgument.getId(context, "track");
        int amount = IntegerArgumentType.getInteger(context, "amount");
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        ProficiencyTable table = ProficiencyTables.get(trackId);
        if (table == null) {
            context.getSource().sendFailure(Component.translatable("command.riftcharms.unknown_track", trackId.toString()));
            return 0;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        int before = ProficiencyManager.getPoints(player, trackId);
        long target = (long) before + amount;
        int after = (int) Math.max(0, Math.min(table.maxThreshold(), target));
        data.setProficiencyPoints(player.getUUID(), trackId, after);
        syncAfterChange(player);
        int beforeLevel = table.levelForPoints(before);
        int afterLevel = table.levelForPoints(after);
        context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.proficiency.updated",
                CommandSupport.trackName(trackId), before, after, beforeLevel, afterLevel), false);
        return 1;
    }

    private static int setLevel(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation trackId = ResourceLocationArgument.getId(context, "track");
        int level = IntegerArgumentType.getInteger(context, "level");
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        ProficiencyTable table = ProficiencyTables.get(trackId);
        if (table == null) {
            context.getSource().sendFailure(Component.translatable("command.riftcharms.unknown_track", trackId.toString()));
            return 0;
        }
        if (level > table.maxLevel()) {
            context.getSource().sendFailure(Component.translatable("command.riftcharms.proficiency.level_range",
                    table.maxLevel()));
            return 0;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        int before = ProficiencyManager.getPoints(player, trackId);
        int beforeLevel = table.levelForPoints(before);
        int points = level == 0 ? 0 : table.levelThresholds().get(level - 1);
        data.setProficiencyPoints(player.getUUID(), trackId, points);
        syncAfterChange(player);
        int afterLevel = table.levelForPoints(points);
        context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.proficiency.updated",
                CommandSupport.trackName(trackId), before, points, beforeLevel, afterLevel), false);
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> context, ResourceLocation trackId)
            throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        if (trackId == null) {
            List<ResourceLocation> stored = List.copyOf(data.getProficiencyPoints(player.getUUID()).keySet());
            for (ResourceLocation id : stored) {
                data.setProficiencyPoints(player.getUUID(), id, 0);
            }
            syncAfterChange(player);
            context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.proficiency.reset_all",
                    player.getGameProfile().getName()), false);
            return 1;
        }
        if (ProficiencyTables.get(trackId) == null) {
            context.getSource().sendFailure(Component.translatable("command.riftcharms.unknown_track", trackId.toString()));
            return 0;
        }
        data.setProficiencyPoints(player.getUUID(), trackId, 0);
        syncAfterChange(player);
        context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.proficiency.reset",
                CommandSupport.trackName(trackId)), false);
        return 1;
    }

    private static void syncAfterChange(ServerPlayer player) {
        PassiveSelection.pruneInvalid(player);
        ActiveSkillSelection.pruneInvalid(player);
        ThresholdEffectManager.reconcile(player);
    }

    private static void sendLine(CommandSourceStack source, ServerPlayer player, ResourceLocation trackId,
                                 ProficiencyTable table) {
        int points = ProficiencyManager.getPoints(player, trackId);
        int level = table.levelForPoints(points);
        int next = table.nextThreshold(level);
        if (next < 0) {
            source.sendSuccess(() -> Component.translatable("command.riftcharms.proficiency.line_max",
                    CommandSupport.trackName(trackId), level, table.maxLevel(), points), false);
        } else {
            source.sendSuccess(() -> Component.translatable("command.riftcharms.proficiency.line",
                    CommandSupport.trackName(trackId), level, table.maxLevel(), points, next), false);
        }
    }
}
