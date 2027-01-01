package com.xcc.riftcharms.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.xcc.riftcharms.affix.ActiveSkillCatalog;
import com.xcc.riftcharms.affix.ActiveSkillSelection;
import com.xcc.riftcharms.affix.PassiveCatalog;
import com.xcc.riftcharms.affix.PassiveEffects;
import com.xcc.riftcharms.affix.PassiveSelection;
import com.xcc.riftcharms.affix.PlayerProgressData;
import com.xcc.riftcharms.affix.SkillEquipResult;
import com.xcc.riftcharms.data.ActiveSkillDefinition;
import com.xcc.riftcharms.data.PassiveDefinition;
import com.xcc.riftcharms.tag.ThresholdEffectManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 技能装配调试命令（管理级，权限等级 2）：查看技能状态、直接装配/卸下/清空。
 *
 * <p>装配校验与角色面板共用 {@link PassiveSelection} / {@link ActiveSkillSelection}（解锁、栏位上限、同级唯一），
 * 失败时返回具体原因。
 */
final class SkillCommands {

    private SkillCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("skill")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("list")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> {
                                    sendList(context.getSource(), EntityArgument.getPlayer(context, "player"));
                                    return 1;
                                })))
                .then(Commands.literal("equip")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.literal("passive")
                                        .then(passiveArg().executes(context -> report(
                                                context.getSource(),
                                                EntityArgument.getPlayer(context, "player"),
                                                ResourceLocationArgument.getId(context, "id"),
                                                true, true,
                                                PassiveSelection.equip(EntityArgument.getPlayer(context, "player"),
                                                        ResourceLocationArgument.getId(context, "id"))))))
                                .then(Commands.literal("active")
                                        .then(activeArg().executes(context -> report(
                                                context.getSource(),
                                                EntityArgument.getPlayer(context, "player"),
                                                ResourceLocationArgument.getId(context, "id"),
                                                false, true,
                                                ActiveSkillSelection.equip(EntityArgument.getPlayer(context, "player"),
                                                        ResourceLocationArgument.getId(context, "id"))))))))
                .then(Commands.literal("unequip")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.literal("passive")
                                        .then(passiveArg().executes(context -> report(
                                                context.getSource(),
                                                EntityArgument.getPlayer(context, "player"),
                                                ResourceLocationArgument.getId(context, "id"),
                                                true, false,
                                                PassiveSelection.unequip(EntityArgument.getPlayer(context, "player"),
                                                        ResourceLocationArgument.getId(context, "id"))))))
                                .then(Commands.literal("active")
                                        .then(activeArg().executes(context -> report(
                                                context.getSource(),
                                                EntityArgument.getPlayer(context, "player"),
                                                ResourceLocationArgument.getId(context, "id"),
                                                false, false,
                                                ActiveSkillSelection.unequip(EntityArgument.getPlayer(context, "player"),
                                                        ResourceLocationArgument.getId(context, "id"))))))))
                .then(Commands.literal("clear")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> {
                                    ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                    MinecraftServer server = player.getServer();
                                    if (server == null) {
                                        return 0;
                                    }
                                    PlayerProgressData data = PlayerProgressData.get(server);
                                    int passives = data.getEquippedPassives(player.getUUID()).size();
                                    int actives = data.getEquippedActives(player.getUUID()).size();
                                    data.setEquippedPassives(player.getUUID(), List.of());
                                    data.setEquippedActives(player.getUUID(), List.of());
                                    ThresholdEffectManager.reconcile(player);
                                    context.getSource().sendSuccess(() -> Component.translatable(
                                            "command.riftcharms.skill.cleared", passives, actives), false);
                                    return 1;
                                })));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> passiveArg() {
        return Commands.argument("id", ResourceLocationArgument.id()).suggests((context, builder) ->
                CommandSupport.suggestIds(builder, PassiveCatalog.all().keySet()));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> activeArg() {
        return Commands.argument("id", ResourceLocationArgument.id()).suggests((context, builder) ->
                CommandSupport.suggestIds(builder, ActiveSkillCatalog.all().keySet()));
    }

    private static int report(CommandSourceStack source, ServerPlayer player, ResourceLocation skillId,
                              boolean passive, boolean equip, SkillEquipResult result) {
        Component kind = Component.translatable(passive
                ? "command.riftcharms.kind.passive" : "command.riftcharms.kind.active");
        if (result == SkillEquipResult.SUCCESS) {
            String key = equip ? "command.riftcharms.skill.equipped" : "command.riftcharms.skill.unequipped";
            source.sendSuccess(() -> Component.translatable(key, kind, CommandSupport.skillName(skillId)), false);
            return 1;
        }
        Component message = switch (result) {
            case ALREADY_EQUIPPED -> Component.translatable("command.riftcharms.skill.fail.already_equipped",
                    CommandSupport.skillName(skillId));
            case NOT_EQUIPPED -> Component.translatable("command.riftcharms.skill.fail.not_equipped",
                    CommandSupport.skillName(skillId));
            case UNKNOWN_ID -> Component.translatable(passive
                    ? "command.riftcharms.unknown_passive" : "command.riftcharms.unknown_active",
                    skillId.toString());
            case NOT_UNLOCKED -> Component.translatable("command.riftcharms.skill.fail.not_unlocked",
                    CommandSupport.skillName(skillId));
            case SLOTS_FULL -> Component.translatable("command.riftcharms.skill.fail.slots_full", kind,
                    passive ? PassiveSelection.slotLimit(player) : ActiveSkillSelection.slotLimit(player));
            case SAME_LEVEL_CONFLICT -> {
                PassiveDefinition definition = PassiveCatalog.get(skillId);
                int level = definition == null ? 0 : definition.level();
                Component existing = findSameLevelPassive(player, level);
                yield Component.translatable("command.riftcharms.skill.fail.same_level", level, existing);
            }
            case LOCKED -> Component.translatable("command.riftcharms.skill.fail.locked");
            default -> Component.translatable("command.riftcharms.skill.fail.unknown", skillId.toString());
        };
        source.sendFailure(message);
        return 0;
    }

    private static Component findSameLevelPassive(ServerPlayer player, int level) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return Component.translatable("command.riftcharms.none");
        }
        for (ResourceLocation equippedId : PlayerProgressData.get(server).getEquippedPassives(player.getUUID())) {
            PassiveDefinition equipped = PassiveCatalog.get(equippedId);
            if (equipped != null && equipped.level() == level) {
                return CommandSupport.skillName(equippedId);
            }
        }
        return Component.translatable("command.riftcharms.none");
    }

    private static void sendList(CommandSourceStack source, ServerPlayer player) {
        source.sendSuccess(() -> Component.translatable("command.riftcharms.skill.list_header",
                player.getGameProfile().getName()), false);
        MinecraftServer server = player.getServer();
        PlayerProgressData data = server == null ? null : PlayerProgressData.get(server);
        List<ResourceLocation> equippedPassives = data == null ? List.of() : data.getEquippedPassives(player.getUUID());
        List<ResourceLocation> equippedActives = data == null ? List.of() : data.getEquippedActives(player.getUUID());

        PassiveCatalog.all().entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<ResourceLocation, PassiveDefinition> entry) ->
                                entry.getValue().proficiency())
                        .thenComparingInt(entry -> entry.getValue().level())
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> {
                    ResourceLocation id = entry.getKey();
                    PassiveDefinition definition = entry.getValue();
                    Component status = passiveStatus(player, definition, equippedPassives.contains(id),
                            PassiveEffects.isUnlocked(player, definition));
                    source.sendSuccess(() -> Component.translatable("command.riftcharms.skill.list_passive",
                            CommandSupport.skillName(id), CommandSupport.trackName(definition.proficiency()),
                            definition.level(), status), false);
                });
        ActiveSkillCatalog.all().entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<ResourceLocation, ActiveSkillDefinition> entry) ->
                                entry.getValue().proficiency())
                        .thenComparingInt(entry -> entry.getValue().level())
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> {
                    ResourceLocation id = entry.getKey();
                    ActiveSkillDefinition definition = entry.getValue();
                    Component status = activeStatus(ActiveSkillSelection.isUnlocked(player, definition),
                            equippedActives.contains(id));
                    source.sendSuccess(() -> Component.translatable("command.riftcharms.skill.list_active",
                            CommandSupport.skillName(id), CommandSupport.trackName(definition.proficiency()),
                            definition.level(), status), false);
                });
    }

    private static Component passiveStatus(ServerPlayer player, PassiveDefinition definition, boolean equipped,
                                           boolean unlocked) {
        if (equipped) {
            return Component.translatable(PassiveEffects.isUnlocked(player, definition)
                    ? "command.riftcharms.skill.status.active"
                    : "command.riftcharms.skill.status.inactive");
        }
        return Component.translatable(unlocked
                ? "screen.riftcharms.skill.status.available"
                : "screen.riftcharms.skill.status.locked");
    }

    private static Component activeStatus(boolean unlocked, boolean equipped) {
        if (equipped) {
            return Component.translatable("screen.riftcharms.skill.status.equipped");
        }
        return Component.translatable(unlocked
                ? "screen.riftcharms.skill.status.available"
                : "screen.riftcharms.skill.status.locked");
    }
}
