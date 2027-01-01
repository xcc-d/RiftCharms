package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.ActiveSkillDefinition;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 主动技能定义注册中心：保存数据包重载后的全部主动技能，以技能 ID 为键（design D9.8）。
 */
public final class ActiveSkillCatalog {

    private static volatile Map<ResourceLocation, ActiveSkillDefinition> skills = Map.of();

    private ActiveSkillCatalog() {
    }

    public static void replace(Map<ResourceLocation, ActiveSkillDefinition> loaded) {
        skills = Map.copyOf(loaded);
    }

    public static Map<ResourceLocation, ActiveSkillDefinition> all() {
        return skills;
    }

    public static ActiveSkillDefinition get(ResourceLocation skillId) {
        return skills.get(skillId);
    }
}
