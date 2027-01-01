package com.xcc.riftcharms;

import com.mojang.logging.LogUtils;
import com.xcc.riftcharms.config.RiftCharmsConfig;
import com.xcc.riftcharms.curio.ModCharmItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

/**
 * Rift Charms（裂隙饰品）模组入口。
 *
 * <p>设计见 docs/design.md，开发约束见 docs/conventions.md，排期见 docs/roadmap.md。
 */
@Mod(RiftCharms.MODID)
public class RiftCharms {

    public static final String MODID = "riftcharms";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** 物品注册器（饰品物品注册入口，饰品类不得持有属性字段，见 design D3.1） */
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, MODID);

    /** 创造模式标签页注册器 */
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    /** 模组创造标签页；图标暂用紫水晶碎片占位，首批饰品物品落地后替换 */
    public static final RegistryObject<CreativeModeTab> RIFT_CHARMS_TAB =
            CREATIVE_TABS.register("riftcharms", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.riftcharms"))
                    .icon(() -> new ItemStack(Items.AMETHYST_SHARD))
                    .build());

    public RiftCharms() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModCharmItems.init();
        com.xcc.riftcharms.dungeon.ModDungeonItems.init();
        ITEMS.register(modBus);
        com.xcc.riftcharms.dungeon.ModDungeonBlocks.BLOCKS.register(modBus);
        CREATIVE_TABS.register(modBus);
        modBus.addListener(this::addCreativeTabContents);
        com.xcc.riftcharms.tag.TagRuleSync.register();
        com.xcc.riftcharms.tag.CharacterInfoNetwork.register();
        com.xcc.riftcharms.curio.ItemEffectSync.register();
        com.xcc.riftcharms.dungeon.DungeonNetwork.register();
        com.xcc.riftcharms.dungeon.TalentNetwork.register();
        net.minecraftforge.fml.ModLoadingContext.get()
                .registerConfig(ModConfig.Type.COMMON, RiftCharmsConfig.SPEC);

        LOGGER.info("Rift Charms 初始化（MC 1.20.1 / Forge 47.x）");
    }

    /** 把本模组饰品填入专属创造标签页。 */
    private void addCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() == RIFT_CHARMS_TAB.get()) {
            ModCharmItems.ALL.forEach(item -> event.accept(item.get()));
            event.accept(com.xcc.riftcharms.dungeon.ModDungeonItems.RIFT_KEY.get());
            event.accept(com.xcc.riftcharms.dungeon.ModDungeonItems.RIFT_SHARD.get());
        }
    }
}
