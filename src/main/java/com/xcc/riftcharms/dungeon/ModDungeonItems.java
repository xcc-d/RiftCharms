package com.xcc.riftcharms.dungeon;

import com.xcc.riftcharms.RiftCharms;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.RegistryObject;

/** 地牢相关物品：裂隙钥匙（一次性入场消耗品）与裂隙残晶（Boss 进度材料占位）。 */
public final class ModDungeonItems {

    private ModDungeonItems() {
    }

    public static void init() {
    }

    public static final RegistryObject<Item> RIFT_KEY = RiftCharms.ITEMS.register(
            "rift_key", () -> new DungeonKeyItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> RIFT_SHARD = RiftCharms.ITEMS.register(
            "rift_shard", () -> new Item(new Item.Properties()));
}
