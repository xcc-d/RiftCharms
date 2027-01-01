package com.xcc.riftcharms.data;

import com.xcc.riftcharms.RiftCharms;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.data.ExistingFileHelper;
import top.theillusivec4.curios.api.CuriosDataProvider;

/**
 * Curios 数据生成：注册 7 个通用饰品栏（{@code rift_charm}）并挂到玩家（roadmap P0-T02、design D3.1）。
 *
 * <p>生成结果位于 {@code data/riftcharms/curios/}；槽位佩戴校验使用 {@code curios:tag}
 * 校验器，读取物品标签 {@code curios:rift_charm}。
 */
public class ModCuriosDataProvider extends CuriosDataProvider {

    /** 槽位 id：7 个通用饰品栏。 */
    public static final String RIFT_CHARM_SLOT = "rift_charm";

    /** 槽位数量（design D3.1：玩家最多装备 7 件饰品）。 */
    public static final int RIFT_CHARM_SLOT_SIZE = 7;

    public ModCuriosDataProvider(PackOutput output,
                                 ExistingFileHelper existingFileHelper,
                                 CompletableFuture<HolderLookup.Provider> registries) {
        super(RiftCharms.MODID, output, existingFileHelper, registries);
    }

    @Override
    public void generate(HolderLookup.Provider provider, ExistingFileHelper existingFileHelper) {
        createSlot(RIFT_CHARM_SLOT)
                .size(RIFT_CHARM_SLOT_SIZE)
                .order(200)
                .icon(new ResourceLocation("curios", "slot/empty_charm_slot"))
                .addValidator(new ResourceLocation("curios", "tag"));

        createEntities("rift_charms")
                .addPlayer()
                .addSlots(RIFT_CHARM_SLOT);
    }
}
