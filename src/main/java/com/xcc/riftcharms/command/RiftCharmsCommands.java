package com.xcc.riftcharms.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.tag.TagCountCommand;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 模组命令统一注册入口（roadmap P0-T14）：所有子命令挂在 {@code /riftcharms} 根节点下。
 *
 * <p>权限分层：玩家级（status / tagcount 查询自身）、管理级（权限等级 2）、调试级（权限等级 2 且 debugMode 开启）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RiftCharmsCommands {

    private RiftCharmsCommands() {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("riftcharms");
        root.then(TagCountCommand.node());
        root.then(StatusCommand.node());
        root.then(BondCommands.node());
        root.then(ProficiencyCommands.node());
        root.then(SkillCommands.node());
        root.then(SlotsCommands.node());
        root.then(DungeonCommands.node());
        root.then(DungeonCommands.leaveNode());
        root.then(DungeonCommands.levelNode());
        root.then(DungeonCommands.talentNode());
        DebugCommands.nodes().forEach(root::then);
        event.getDispatcher().register(root);
    }
}
