package com.xcc.riftcharms.command;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * 命令层通用辅助（roadmap P0-T14）：补全列表与统一的显示名拼接。
 */
final class CommandSupport {

    private CommandSupport() {
    }

    /** 按已加载的数据 ID 生成补全建议（过滤前缀，支持数据包新增条目自动出现）。 */
    static CompletableFuture<Suggestions> suggestIds(SuggestionsBuilder builder, Collection<ResourceLocation> ids) {
        String remaining = builder.getRemainingLowerCase();
        Stream<String> candidates = ids.stream()
                .map(ResourceLocation::toString)
                .filter(id -> id.toLowerCase().startsWith(remaining))
                .sorted();
        candidates.forEach(builder::suggest);
        return builder.buildFuture();
    }

    /** 技能显示名：skill.<namespace>.<path>（design D9.4）。 */
    static Component skillName(ResourceLocation id) {
        return Component.translatable("skill." + id.getNamespace() + "." + id.getPath());
    }

    /** 专精类型显示名：proficiency.<namespace>.<path>（design D9.4）。 */
    static Component trackName(ResourceLocation id) {
        return Component.translatable("proficiency." + id.getNamespace() + "." + id.getPath());
    }

    /** 用逗号拼接多个文本组件；空列表返回“无”的翻译组件。 */
    static Component joinNames(List<Component> names) {
        if (names.isEmpty()) {
            return Component.translatable("command.riftcharms.none");
        }
        MutableComponent joined = Component.empty();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                joined.append(Component.literal(", "));
            }
            joined.append(names.get(i));
        }
        return joined;
    }
}
