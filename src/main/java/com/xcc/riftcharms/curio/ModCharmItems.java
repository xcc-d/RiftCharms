package com.xcc.riftcharms.curio;

import com.xcc.riftcharms.RiftCharms;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.RegistryObject;

/**
 * 垂直切片阶段的饰品注册（roadmap P0-T01 / P0-T02）。
 *
 * <p>饰品 id 为 {@code riftcharms:charm_<name>}，纯标签载体，不可堆叠。
 * 每个切片标签至少 6 个不同饰品，才能凑满 6 件档位。
 */
public final class ModCharmItems {

    private ModCharmItems() {
    }

    /** 触发类加载，确保饰品 RegistryObject 在 RegisterEvent 触发前完成登记。 */
    public static void init() {
        // 静态字段初始化即完成 ITEMS.register
    }

    // berserker 标签（6 个，保证可测试 6 件档）
    public static final RegistryObject<Item> CHARM_EMBERFANG = register("charm_emberfang");
    public static final RegistryObject<Item> CHARM_BLOODOATH = register("charm_bloodoath");
    public static final RegistryObject<Item> CHARM_ASHEN_CLEAVER = register("charm_ashen_cleaver");
    public static final RegistryObject<Item> CHARM_WOLFHEART = register("charm_wolfheart");
    public static final RegistryObject<Item> CHARM_RUBY_RAGE = register("charm_ruby_rage");
    public static final RegistryObject<Item> CHARM_BONE_TOTEM = register("charm_bone_totem");

    // glass_cannon 标签（6 个，保证可测试 6 件档）
    public static final RegistryObject<Item> CHARM_GLASSHEART = register("charm_glassheart");
    public static final RegistryObject<Item> CHARM_SHATTERPRISM = register("charm_shatterprism");
    public static final RegistryObject<Item> CHARM_FRAGILE_EDGE = register("charm_fragile_edge");
    public static final RegistryObject<Item> CHARM_MIRROR_SHARD = register("charm_mirror_shard");
    public static final RegistryObject<Item> CHARM_ICICLE_LOOP = register("charm_icicle_loop");
    public static final RegistryObject<Item> CHARM_HOLLOW_ORB = register("charm_hollow_orb");

    // 小羁绊标签饰品（无大流派标签，前期 Boss 掉落池）
    public static final RegistryObject<Item> CHARM_WINDSTEP = register("charm_windstep");
    public static final RegistryObject<Item> CHARM_NIMBLE_RING = register("charm_nimble_ring");
    public static final RegistryObject<Item> CHARM_IRONROOT = register("charm_ironroot");
    public static final RegistryObject<Item> CHARM_STONEHEART = register("charm_stoneheart");
    public static final RegistryObject<Item> CHARM_CLEAR_MIND = register("charm_clear_mind");
    public static final RegistryObject<Item> CHARM_FOCUS_LENS = register("charm_focus_lens");

    /** 全部饰品，供创造标签页等遍历使用。 */
    public static final List<RegistryObject<Item>> ALL = List.of(
            CHARM_EMBERFANG, CHARM_BLOODOATH, CHARM_ASHEN_CLEAVER,
            CHARM_WOLFHEART, CHARM_RUBY_RAGE, CHARM_BONE_TOTEM,
            CHARM_GLASSHEART, CHARM_SHATTERPRISM, CHARM_FRAGILE_EDGE,
            CHARM_MIRROR_SHARD, CHARM_ICICLE_LOOP, CHARM_HOLLOW_ORB,
            CHARM_WINDSTEP, CHARM_NIMBLE_RING,
            CHARM_IRONROOT, CHARM_STONEHEART,
            CHARM_CLEAR_MIND, CHARM_FOCUS_LENS
    );

    private static RegistryObject<Item> register(String name) {
        return RiftCharms.ITEMS.register(name, () -> new CharmItem(new Item.Properties().stacksTo(1)));
    }
}
