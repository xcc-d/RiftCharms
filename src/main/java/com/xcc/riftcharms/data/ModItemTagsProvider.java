package com.xcc.riftcharms.data;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.curio.ModCharmItems;
import com.xcc.riftcharms.tag.ModTags;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.ItemTagsProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.data.ExistingFileHelper;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;

/**
 * 物品标签生成器：产出 {@code data/riftcharms/tags/items/tag_*.json}（design D9.1、roadmap P0-T01）。
 *
 * <p>标签文件不手写，改动后重新运行 {@code runData}。
 */
public class ModItemTagsProvider extends ItemTagsProvider {

    public ModItemTagsProvider(PackOutput output,
                               CompletableFuture<HolderLookup.Provider> lookupProvider,
                               CompletableFuture<TagLookup<Block>> blockTags,
                               @Nullable ExistingFileHelper existingFileHelper) {
        super(output, lookupProvider, blockTags, RiftCharms.MODID, existingFileHelper);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {
        tag(ModTags.Items.TAG_BERSERKER).add(
                ModCharmItems.CHARM_EMBERFANG.get(),
                ModCharmItems.CHARM_BLOODOATH.get(),
                ModCharmItems.CHARM_ASHEN_CLEAVER.get(),
                ModCharmItems.CHARM_WOLFHEART.get(),
                ModCharmItems.CHARM_RUBY_RAGE.get(),
                ModCharmItems.CHARM_BONE_TOTEM.get()
        );

        tag(ModTags.Items.TAG_GLASS_CANNON).add(
                ModCharmItems.CHARM_GLASSHEART.get(),
                ModCharmItems.CHARM_SHATTERPRISM.get(),
                ModCharmItems.CHARM_FRAGILE_EDGE.get(),
                ModCharmItems.CHARM_MIRROR_SHARD.get(),
                ModCharmItems.CHARM_ICICLE_LOOP.get(),
                ModCharmItems.CHARM_HOLLOW_ORB.get()
        );

        tag(ModTags.Items.TAG_SWIFT).add(
                ModCharmItems.CHARM_WINDSTEP.get(),
                ModCharmItems.CHARM_NIMBLE_RING.get()
        );
        tag(ModTags.Items.TAG_GUARD).add(
                ModCharmItems.CHARM_IRONROOT.get(),
                ModCharmItems.CHARM_STONEHEART.get()
        );
        tag(ModTags.Items.TAG_FOCUS).add(
                ModCharmItems.CHARM_CLEAR_MIND.get(),
                ModCharmItems.CHARM_FOCUS_LENS.get()
        );

        // Curios 槽位校验标签：切片饰品全部可佩戴到 rift_charm 槽位（roadmap P0-T02）
        tag(ModTags.Items.CURIO_RIFT_CHARM).add(
                ModCharmItems.ALL.stream().map(RegistryObject::get).toArray(Item[]::new)
        );
    }
}
