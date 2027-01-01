package com.xcc.riftcharms.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xcc.riftcharms.affix.ActiveSkillCatalog;
import com.xcc.riftcharms.affix.PassiveCatalog;
import com.xcc.riftcharms.affix.PassiveEffects;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.ProficiencyTables;
import com.xcc.riftcharms.config.RiftCharmsConfig;
import com.xcc.riftcharms.curio.ItemEffects;
import com.xcc.riftcharms.data.EffectDescription;
import com.xcc.riftcharms.data.RuleType;
import com.xcc.riftcharms.tag.TagThresholds;
import com.xcc.riftcharms.tag.TagTracker;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 数据核查与调试命令：{@code data}（权限等级 2）、{@code effects}/{@code rules}/{@code state reset ... confirm}（权限等级 2 且 debugMode 开启）。
 */
final class DebugCommands {

    private DebugCommands() {
    }

    static List<LiteralArgumentBuilder<CommandSourceStack>> nodes() {
        Predicate<CommandSourceStack> debug = source ->
                source.hasPermission(2) && RiftCharmsConfig.DEBUG_MODE.get();
        return List.of(
                Commands.literal("data")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> sendData(context.getSource())),
                Commands.literal("effects")
                        .requires(debug)
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayer();
                            if (player == null) {
                                context.getSource().sendFailure(Component.translatable("command.riftcharms.player_only"));
                                return 0;
                            }
                            sendEffects(context.getSource(), player);
                            return 1;
                        })
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> {
                                    sendEffects(context.getSource(), EntityArgument.getPlayer(context, "player"));
                                    return 1;
                                })),
                Commands.literal("rules")
                        .requires(debug)
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayer();
                            if (player == null) {
                                context.getSource().sendFailure(Component.translatable("command.riftcharms.player_only"));
                                return 0;
                            }
                            sendRules(context.getSource(), player);
                            return 1;
                        })
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> {
                                    sendRules(context.getSource(), EntityArgument.getPlayer(context, "player"));
                                    return 1;
                                })),
                Commands.literal("state")
                        .requires(debug)
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.literal("confirm")
                                                .executes(context -> {
                                                    ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                                    MinecraftServer server = player.getServer();
                                                    if (server == null) {
                                                        return 0;
                                                    }
                                                    PlayerProgressData.get(server).clearPlayer(player.getUUID());
                                                    TagTracker.recalculate(player);
                                                    ThresholdEffectManager.reconcile(player);
                                                    context.getSource().sendSuccess(() -> Component.translatable(
                                                            "command.riftcharms.state.reset_done",
                                                            player.getGameProfile().getName()), false);
                                                    return 1;
                                                })))));
    }

    private static int sendData(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("command.riftcharms.data.header"), false);
        sendDataLine(source, "thresholds", TagThresholds.tables().keySet());
        sendDataLine(source, "item_effects", ItemEffects.tables().keySet());
        sendDataLine(source, "proficiency", ProficiencyTables.tables().keySet());
        sendDataLine(source, "passives", PassiveCatalog.all().keySet());
        sendDataLine(source, "active_skills", ActiveSkillCatalog.all().keySet());
        return 1;
    }

    private static void sendDataLine(CommandSourceStack source, String category, Collection<ResourceLocation> ids) {
        List<Component> names = new ArrayList<>();
        ids.stream().sorted(ResourceLocation::compareTo)
                .forEach(id -> names.add(Component.literal(id.toString())));
        Component joined = CommandSupport.joinNames(names);
        source.sendSuccess(() -> Component.translatable("command.riftcharms.data.line",
                Component.translatable("command.riftcharms.data." + category), ids.size(), joined), false);
    }

    private static void sendEffects(CommandSourceStack source, ServerPlayer player) {
        source.sendSuccess(() -> Component.translatable("command.riftcharms.effects.header",
                player.getGameProfile().getName()), false);
        int count = 0;
        for (TagThresholds.ActiveEffect effect : TagThresholds.activeEffects(player)) {
            count++;
            source.sendSuccess(() -> Component.translatable("command.riftcharms.effects.line",
                    effect.sourceKey(), EffectDescription.describe(effect.effect())), false);
        }
        for (ItemEffects.ActiveEffect effect : ItemEffects.activeEffects(player)) {
            count++;
            source.sendSuccess(() -> Component.translatable("command.riftcharms.effects.line",
                    effect.sourceKey(), EffectDescription.describe(effect.effect())), false);
        }
        for (PassiveEffects.ActiveEffect effect : PassiveEffects.activeEffects(player)) {
            count++;
            source.sendSuccess(() -> Component.translatable("command.riftcharms.effects.line",
                    effect.sourceKey(), EffectDescription.describe(effect.effect())), false);
        }
        if (count == 0) {
            source.sendSuccess(() -> Component.translatable("command.riftcharms.effects.none"), false);
        }
        sendRules(source, player);
    }

    private static void sendRules(CommandSourceStack source, ServerPlayer player) {
        source.sendSuccess(() -> Component.translatable("command.riftcharms.rules.header",
                player.getGameProfile().getName()), false);
        for (RuleType rule : RuleType.values()) {
            boolean enabled = ThresholdEffectManager.hasRule(player, rule);
            Component ruleName = Component.translatable(
                    "command.riftcharms.rule." + rule.name().toLowerCase(Locale.ROOT));
            Component status = Component.translatable(enabled
                    ? "command.riftcharms.on" : "command.riftcharms.off");
            source.sendSuccess(() -> Component.translatable("command.riftcharms.rules.line", ruleName, status), false);
        }
        double multiplier = ThresholdEffectManager.damageTakenMultiplier(player);
        String formatted = BigDecimal.valueOf(multiplier).stripTrailingZeros().toPlainString();
        source.sendSuccess(() -> Component.translatable("command.riftcharms.rules.damage_multiplier", formatted), false);
    }
}
