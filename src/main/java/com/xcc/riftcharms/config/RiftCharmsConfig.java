package com.xcc.riftcharms.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 模组通用配置（COMMON）。
 */
public final class RiftCharmsConfig {

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    /** 调试模式：开启后才注册调试命令（如 /riftcharms tagcount）。 */
    public static final ForgeConfigSpec.BooleanValue DEBUG_MODE = BUILDER
            .comment("Enable debug commands such as /riftcharms tagcount")
            .define("debugMode", false);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    private RiftCharmsConfig() {
    }
}
