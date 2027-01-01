package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.data.PassiveDefinition;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 被动定义注册中心：保存数据包重载后的全部被动，以被动 ID 为键（design D9.7）。
 */
public final class PassiveCatalog {

    private static volatile Map<ResourceLocation, PassiveDefinition> passives = Map.of();

    private PassiveCatalog() {
    }

    public static void replace(Map<ResourceLocation, PassiveDefinition> loaded) {
        passives = Map.copyOf(loaded);
    }

    public static Map<ResourceLocation, PassiveDefinition> all() {
        return passives;
    }

    public static PassiveDefinition get(ResourceLocation passiveId) {
        return passives.get(passiveId);
    }
}
