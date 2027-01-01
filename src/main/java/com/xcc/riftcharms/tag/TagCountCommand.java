package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.config.RiftCharmsConfig;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

/**
 * 标签计数命令：{@code /riftcharms tagcount [player]}，仅在配置开启 debugMode 时可用（conventions C5）；
 * 指定其他玩家需要权限等级 2。输出包含饰品实际件数与持久化共鸣加值的拆分。
 */
public final class TagCountCommand {

    private TagCountCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("tagcount")
                .requires(source -> RiftCharmsConfig.DEBUG_MODE.get())
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayer();
                    if (player == null) {
                        context.getSource().sendFailure(Component.translatable("command.riftcharms.player_only"));
                        return 0;
                    }
                    sendCounts(context.getSource(), player);
                    return 1;
                })
                .then(Commands.argument("player", EntityArgument.player())
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> {
                            ServerPlayer player = EntityArgument.getPlayer(context, "player");
                            sendCounts(context.getSource(), player);
                            return 1;
                        }));
    }

    private static void sendCounts(CommandSourceStack source, ServerPlayer player) {
        Map<TagKey<Item>, Integer> counts = TagTracker.getCounts(player);
        if (counts.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.riftcharms.tagcount.empty"), false);
            return;
        }
        Map<TagKey<Item>, Integer> base = TagTracker.getBaseCounts(player);
        MinecraftServer server = player.getServer();
        PlayerProgressData progress = server == null ? null : PlayerProgressData.get(server);
        counts.entrySet().stream()
                .sorted((a, b) -> a.getKey().location().compareTo(b.getKey().location()))
                .forEach(entry -> {
                    ResourceLocation tagId = entry.getKey().location();
                    int actual = base.getOrDefault(entry.getKey(), 0);
                    int bonus = progress == null ? 0 : progress.getBondBonus(player.getUUID(), tagId);
                    source.sendSuccess(() -> Component.translatable("command.riftcharms.bond.line",
                            tagId.toString(), entry.getValue(), actual, bonus, TagTracker.maxTier(tagId)), false);
                });
    }
}
