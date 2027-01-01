package com.xcc.riftcharms.data;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.curio.CharmSlots;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.data.ExistingFileHelper;
import top.theillusivec4.curios.api.CuriosDataProvider;

/**
 * Curios 数据生成：注册通用饰品栏（{@code rift_charm}，初始 4 个栏位）并挂到玩家（roadmap P0-T02、design D3.1）。
 *
 * <p>生成结果位于 {@code data/riftcharms/curios/}；槽位佩戴校验使用 {@code curios:tag}
 * 校验器，读取物品标签 {@code curios:rift_charm}。
 */
public class ModCuriosDataProvider extends CuriosDataProvider {

    public ModCuriosDataProvider(PackOutput output,
                                 ExistingFileHelper existingFileHelper,
                                 CompletableFuture<HolderLookup.Provider> registries) {
        super(RiftCharms.MODID, output, existingFileHelper, registries);
    }

    @Override
    public void generate(HolderLookup.Provider provider, ExistingFileHelper existingFileHelper) {
        createSlot(CharmSlots.RIFT_CHARM)
                .size(CharmSlots.RIFT_CHARM_SIZE)
                .order(200)
                .icon(new ResourceLocation("curios", "slot/empty_charm_slot"))
                .addValidator(new ResourceLocation("curios", "tag"));

        createEntities("rift_charms")
                .addPlayer()
                .addSlots(CharmSlots.RIFT_CHARM);
    }
}
