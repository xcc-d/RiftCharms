package com.xcc.riftcharms.affix;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.data.ProficiencyTable;
import java.util.Map;

/**
 * 熟练度表注册中心：保存数据包重载后的表集合，以流派标签 ID 为键（design D9.6）。
 */
public final class ProficiencyTables {

    private static volatile Map<net.minecraft.resources.ResourceLocation, ProficiencyTable> tables = Map.of();

    private ProficiencyTables() {
    }

    public static void replace(Map<net.minecraft.resources.ResourceLocation, ProficiencyTable> loaded) {
        tables = Map.copyOf(loaded);
    }

    public static Map<net.minecraft.resources.ResourceLocation, ProficiencyTable> tables() {
        return tables;
    }

    public static ProficiencyTable get(net.minecraft.resources.ResourceLocation tagId) {
        return tables.get(tagId);
    }
}
