package com.xcc.riftcharms.curio;

/**
 * 裂隙饰品栏位常量（design D3.1，roadmap P0-T02）。
 */
public final class CharmSlots {

    /** Curios 槽位 id：通用裂隙饰品栏。 */
    public static final String RIFT_CHARM = "rift_charm";

    /** 初始槽位数量：玩家初始可装备 4 件饰品（上限占位 7，后续由局外成长解锁，design D3.1）。 */
    public static final int RIFT_CHARM_SIZE = 4;

    private CharmSlots() {
    }
}
