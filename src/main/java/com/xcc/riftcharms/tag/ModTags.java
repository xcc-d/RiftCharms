package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * 本模组所有标签的键定义（design D9.1）。
 *
 * <p>标签 id 统一为 {@code riftcharms:tag_<name>}，由 DataGen 生成 JSON，不手写。
 */
public final class ModTags {

    private ModTags() {
    }

    /** 物品标签键。 */
    public static final class Items {

        /** berserker 流派（design D3）。 */
        public static final TagKey<Item> TAG_BERSERKER = create("tag_berserker");

        /** glass_cannon 流派（design D3）。 */
        public static final TagKey<Item> TAG_GLASS_CANNON = create("tag_glass_cannon");

        /** 小羁绊：疾行（2/3 档）。 */
        public static final TagKey<Item> TAG_SWIFT = create("tag_swift");

        /** 小羁绊：守御（2/4 档）。 */
        public static final TagKey<Item> TAG_GUARD = create("tag_guard");

        /** 小羁绊：专注（2/3/4 档）。 */
        public static final TagKey<Item> TAG_FOCUS = create("tag_focus");

        /** Curios 槽位校验标签：允许佩戴到 {@code rift_charm} 槽位的物品（roadmap P0-T02）。 */
        public static final TagKey<Item> CURIO_RIFT_CHARM =
                ItemTags.create(new ResourceLocation("curios", "rift_charm"));

        private Items() {
        }

        private static TagKey<Item> create(String path) {
            return ItemTags.create(new ResourceLocation(RiftCharms.MODID, path));
        }
    }
}
