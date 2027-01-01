package com.xcc.riftcharms.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.tag.TagTracker;
import com.xcc.riftcharms.tag.TagThresholds;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * 共鸣加值调试命令（管理级，权限等级 2）：直接对某个共鸣标签做 +n/-n。
 *
 * <p>加值持久化在 {@link PlayerProgressData}；最终计数 = 饰品实际件数 + 加值，并夹在 0..该标签最高阈值档
 * （不绕过上限，例如 +n 超过时仍显示最高档 6）。修改后立即重算标签计数与阈值效果。
 */
final class BondCommands {

    /** 单个标签允许存储的加值范围（防止误操作产生极端数值）。 */
    private static final int MAX_ABS_BONUS = 1000;

    private BondCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("bond")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("get")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> getForPlayer(context))
                                .then(Commands.argument("tag", ResourceLocationArgument.id())
                                        .suggests((context, builder) -> CommandSupport.suggestIds(
                                                builder, TagThresholds.tables().keySet()))
                                        .executes(context -> {
                                            ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                            ResourceLocation tagId = ResourceLocationArgument.getId(context, "tag");
                                            if (!TagThresholds.tables().containsKey(tagId)) {
                                                context.getSource().sendFailure(Component.translatable(
                                                        "command.riftcharms.unknown_tag", tagId.toString()));
                                                return 0;
                                            }
                                            sendLine(context.getSource(), player, tagId);
                                            return 1;
                                        }))))
                .then(Commands.literal("add")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("tag", ResourceLocationArgument.id())
                                        .suggests((context, builder) -> CommandSupport.suggestIds(
                                                builder, TagThresholds.tables().keySet()))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-MAX_ABS_BONUS, MAX_ABS_BONUS))
                                                .executes(context -> modify(context, 1))))))
                .then(Commands.literal("set")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("tag", ResourceLocationArgument.id())
                                        .suggests((context, builder) -> CommandSupport.suggestIds(
                                                builder, TagThresholds.tables().keySet()))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-MAX_ABS_BONUS, MAX_ABS_BONUS))
                                                .executes(context -> modify(context, 0))))))
                .then(Commands.literal("clear")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> clear(context, null))
                                .then(Commands.argument("tag", ResourceLocationArgument.id())
                                        .suggests((context, builder) -> CommandSupport.suggestIds(
                                                builder, TagThresholds.tables().keySet()))
                                        .executes(context -> {
                                            ResourceLocation tagId = ResourceLocationArgument.getId(context, "tag");
                                            if (!TagThresholds.tables().containsKey(tagId)) {
                                                context.getSource().sendFailure(Component.translatable(
                                                        "command.riftcharms.unknown_tag", tagId.toString()));
                                                return 0;
                                            }
                                            return clear(context, tagId);
                                        }))));
    }

    private static int getForPlayer(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        MinecraftServer server = player.getServer();
        Map<ResourceLocation, Integer> bonuses = server == null
                ? Map.of()
                : PlayerProgressData.get(server).getBondBonuses(player.getUUID());
        Map<TagKey<Item>, Integer> counts = TagTracker.getCounts(player);
        List<ResourceLocation> tagIds = new ArrayList<>(bonuses.keySet());
        counts.keySet().forEach(key -> {
            if (!tagIds.contains(key.location())) {
                tagIds.add(key.location());
            }
        });
        if (tagIds.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.bond.empty"), false);
            return 1;
        }
        tagIds.sort(ResourceLocation::compareTo);
        for (ResourceLocation tagId : tagIds) {
            sendLine(context.getSource(), player, tagId);
        }
        return 1;
    }

    private static int modify(CommandContext<CommandSourceStack> context, int mode) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation tagId = ResourceLocationArgument.getId(context, "tag");
        if (!TagThresholds.tables().containsKey(tagId)) {
            context.getSource().sendFailure(Component.translatable("command.riftcharms.unknown_tag", tagId.toString()));
            return 0;
        }
        int amount = IntegerArgumentType.getInteger(context, "amount");
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        PlayerProgressData data = PlayerProgressData.get(server);
        int previous = data.getBondBonus(player.getUUID(), tagId);
        long next = mode == 1 ? (long) previous + amount : amount;
        int clamped = (int) Math.max(-MAX_ABS_BONUS, Math.min(MAX_ABS_BONUS, next));
        data.setBondBonus(player.getUUID(), tagId, clamped);
        TagTracker.recalculate(player);
        ThresholdEffectManager.reconcile(player);

        TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
        int actual = TagTracker.getBaseCounts(player).getOrDefault(tagKey, 0);
        int finalCount = TagTracker.getCounts(player).getOrDefault(tagKey, 0);
        int maxTier = TagTracker.maxTier(tagId);
        context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.bond.updated",
                tagId.toString(), actual, clamped, finalCount, maxTier), false);
        return 1;
    }

    private static int clear(CommandContext<CommandSourceStack> context, ResourceLocation tagId)
            throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        PlayerProgressData.get(server).clearBondBonuses(player.getUUID(), tagId);
        TagTracker.recalculate(player);
        ThresholdEffectManager.reconcile(player);
        if (tagId == null) {
            context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.bond.cleared_all",
                    player.getGameProfile().getName()), false);
        } else {
            context.getSource().sendSuccess(() -> Component.translatable("command.riftcharms.bond.cleared",
                    tagId.toString()), false);
        }
        return 1;
    }

    private static void sendLine(CommandSourceStack source, ServerPlayer player, ResourceLocation tagId) {
        MinecraftServer server = player.getServer();
        int bonus = server == null ? 0 : PlayerProgressData.get(server).getBondBonus(player.getUUID(), tagId);
        TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
        int actual = TagTracker.getBaseCounts(player).getOrDefault(tagKey, 0);
        int finalCount = TagTracker.getCounts(player).getOrDefault(tagKey, 0);
        int maxTier = TagTracker.maxTier(tagId);
        source.sendSuccess(() -> Component.translatable("command.riftcharms.bond.line",
                tagId.toString(), finalCount, actual, bonus, maxTier), false);
    }
}
