package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.config.RiftCharmsConfig;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 标签计数调试命令：{@code /riftcharms tagcount}，仅在配置开启 debugMode 时可用（conventions C5）。
 */
@Mod.EventBusSubscriber(modid = RiftCharms.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TagCountCommand {

    private TagCountCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("riftcharms")
                .then(Commands.literal("tagcount")
                        .requires(source -> RiftCharmsConfig.DEBUG_MODE.get())
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            var counts = TagTracker.getCounts(player);
                            if (counts.isEmpty()) {
                                context.getSource().sendSuccess(
                                        () -> Component.translatable("command.riftcharms.tagcount.empty"), false);
                            } else {
                                counts.entrySet().stream()
                                        .sorted((a, b) -> a.getKey().location().compareTo(b.getKey().location()))
                                        .forEach(entry -> context.getSource().sendSuccess(
                                                () -> Component.translatable("command.riftcharms.tagcount.line",
                                                        entry.getKey().location().toString(), entry.getValue()),
                                                false));
                            }
                            return 1;
                        })));
    }
}
