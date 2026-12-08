package dev.apoc.raid.loot;

import dev.apoc.raid.ApocRaid;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The loot container's block, item and block entity, and the {@code apoc_raid:region} loot condition. */
public final class Loot {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocRaid.MODID);
    private static final DeferredRegister<LootItemConditionType> CONDITIONS = DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, ApocRaid.MODID);

    /**
     * A fixture that rolls again every epoch (decided item 29): it cannot be mined in survival, but explosions break it as
     * they break a chest; it is in no tag of what monsters may break.
     */
    public static final DeferredBlock<LootContainerBlock> BLOCK = BLOCKS.register("loot_container",
            () -> new LootContainerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1f, 2.5f).sound(SoundType.WOOD).noLootTable()));
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BLOCK);
    @SuppressWarnings("DataFlowIssue") // the block entity type's data fixer type is null, as for every modded one
    public static final Supplier<BlockEntityType<LootContainerBlockEntity>> BLOCK_ENTITY = BLOCK_ENTITIES.register("loot_container",
            () -> BlockEntityType.Builder.of(LootContainerBlockEntity::new, BLOCK.get()).build(null));
    public static final Supplier<LootItemConditionType> REGION_CONDITION = CONDITIONS.register("region",
            () -> new LootItemConditionType(RegionLootCondition.CODEC));

    private Loot() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        CONDITIONS.register(modBus);
        modBus.addListener(Loot::addToCreativeTab);
    }

    /** A loot container item that places a container of kind {@code type}. */
    public static ItemStack item(ResourceLocation type) {
        ItemStack stack = new ItemStack(ITEM.get());
        CompoundTag data = new CompoundTag();
        data.putString("type", type.toString());
        BlockItem.setBlockEntityData(stack, BLOCK_ENTITY.get(), data);
        stack.set(DataComponents.ITEM_NAME, ContainerType.name(type));
        return stack;
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            for (ResourceLocation type : ContainerTypes.BUILT_IN) event.accept(item(type));
        }
    }
}
