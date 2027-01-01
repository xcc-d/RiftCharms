package com.xcc.riftcharms.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xcc.riftcharms.affix.ActiveSkillCatalog;
import com.xcc.riftcharms.affix.ActiveSkillSelection;
import com.xcc.riftcharms.affix.PassiveCatalog;
import com.xcc.riftcharms.affix.PassiveSelection;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.ProficiencyManager;
import com.xcc.riftcharms.affix.ProficiencyTables;
import com.xcc.riftcharms.data.ProficiencyTable;
import com.xcc.riftcharms.tag.TagTracker;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * 玩家自身状态概要：{@code /riftcharms status}（玩家级，只读）。
 * 输出共鸣计数（含加值拆分）、专精等级与点数、已装配技能与栏位、预设数量。
 */
final class StatusCommand {

    private StatusCommand() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("status").executes(context -> {
            ServerPlayer player = context.getSource().getPlayer();
            if (player == null) {
                context.getSource().sendFailure(Component.translatable("command.riftcharms.player_only"));
                return 0;
            }
            sendStatus(context.getSource(), player);
            return 1;
        });
    }

    private static void sendStatus(CommandSourceStack source, ServerPlayer player) {
        MinecraftServer server = player.getServer();
        String name = player.getGameProfile().getName();
        source.sendSuccess(() -> Component.translatable("command.riftcharms.status.header", name), false);

        Map<ResourceLocation, Integer> bonuses = server == null
                ? Map.of()
                : PlayerProgressData.get(server).getBondBonuses(player.getUUID());
        Map<TagKey<Item>, Integer> counts = TagTracker.getCounts(player);
        if (counts.isEmpty() && bonuses.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.riftcharms.status.bond_empty"), false);
        } else {
            Map<TagKey<Item>, Integer> base = TagTracker.getBaseCounts(player);
            java.util.TreeSet<ResourceLocation> tagIds = new java.util.TreeSet<>();
            counts.keySet().forEach(key -> tagIds.add(key.location()));
            tagIds.addAll(bonuses.keySet());
            for (ResourceLocation tagId : tagIds) {
                TagKey<Item> tagKey = TagKey.create(net.minecraft.core.registries.Registries.ITEM, tagId);
                int finalCount = counts.getOrDefault(tagKey, 0);
                int actual = base.getOrDefault(tagKey, 0);
                int bonus = bonuses.getOrDefault(tagId, 0);
                source.sendSuccess(() -> Component.translatable("command.riftcharms.bond.line",
                        tagId.toString(), finalCount, actual, bonus, TagTracker.maxTier(tagId)), false);
            }
        }

        ProficiencyTables.tables().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    ResourceLocation trackId = entry.getKey();
                    ProficiencyTable table = entry.getValue();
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
                });

        PlayerProgressData progress = server == null ? null : PlayerProgressData.get(server);
        List<ResourceLocation> equippedPassives = progress == null
                ? List.of()
                : progress.getEquippedPassives(player.getUUID());
        List<ResourceLocation> equippedActives = progress == null
                ? List.of()
                : progress.getEquippedActives(player.getUUID());
        int presetCount = progress == null ? 0 : progress.getPresets(player.getUUID()).size();

        List<Component> passiveNames = new ArrayList<>();
        for (ResourceLocation id : equippedPassives) {
            passiveNames.add(PassiveCatalog.get(id) == null ? Component.literal(id.toString()) : CommandSupport.skillName(id));
        }
        List<Component> activeNames = new ArrayList<>();
        for (ResourceLocation id : equippedActives) {
            activeNames.add(ActiveSkillCatalog.get(id) == null ? Component.literal(id.toString()) : CommandSupport.skillName(id));
        }
        source.sendSuccess(() -> Component.translatable("command.riftcharms.status.passives",
                equippedPassives.size(), PassiveSelection.slotLimit(player), CommandSupport.joinNames(passiveNames)), false);
        source.sendSuccess(() -> Component.translatable("command.riftcharms.status.actives",
                equippedActives.size(), ActiveSkillSelection.slotLimit(player), CommandSupport.joinNames(activeNames)), false);
        source.sendSuccess(() -> Component.translatable("command.riftcharms.status.presets", presetCount), false);
    }
}
