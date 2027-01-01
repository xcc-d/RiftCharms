package com.xcc.riftcharms.curio;

import net.minecraft.world.item.Item;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

/**
 * 饰品物品基类：纯标签载体，不持有任何属性字段（design D3.1、conventions C4）。
 *
 * <p>饰品不提供基础属性，羁绊计数完全来自物品所属标签；
 * 实现 {@link ICurioItem} 以获得 Curios 佩戴能力，槽位与佩戴校验由 Curios 数据驱动。
 */
public class CharmItem extends Item implements ICurioItem {

    public CharmItem(Properties properties) {
        super(properties);
    }
}
