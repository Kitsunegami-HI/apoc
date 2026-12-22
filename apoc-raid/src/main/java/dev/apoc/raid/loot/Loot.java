package dev.apoc.raid.loot;

import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The loot container blocks, their items and block entity, and the {@code apoc_raid:region} loot condition. */
public final class Loot {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocRaid.MODID);
    private static final DeferredRegister<LootItemConditionType> CONDITIONS = DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, ApocRaid.MODID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocRaid.MODID);

    /**
     * A fixture that rolls again every epoch (decided item 29): it cannot be mined in survival, but explosions break it as
     * they break a chest; it is in no tag of what monsters may break.
     */
    public static final DeferredBlock<LootContainerBlock> BLOCK = BLOCKS.register("loot_container", () -> new LootContainerBlock(fixture()));
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BLOCK);
    /** On a wall (#86). */
    public static final DeferredBlock<WallContainerBlock> WALL_BLOCK = BLOCKS.register("wall_container", () -> new WallContainerBlock(fixture()));
    public static final DeferredItem<BlockItem> WALL_ITEM = ITEMS.registerSimpleBlockItem(WALL_BLOCK);
    /** Two by two (#86). */
    public static final DeferredBlock<LargeContainerBlock> LARGE_BLOCK = BLOCKS.register("large_container", () -> new LargeContainerBlock(fixture()));
    public static final DeferredItem<BlockItem> LARGE_ITEM = ITEMS.registerSimpleBlockItem(LARGE_BLOCK);
    @SuppressWarnings("DataFlowIssue") // the block entity type's data fixer type is null, as for every modded one
    public static final Supplier<BlockEntityType<LootContainerBlockEntity>> BLOCK_ENTITY = BLOCK_ENTITIES.register("loot_container",
            () -> BlockEntityType.Builder.of(LootContainerBlockEntity::new, BLOCK.get(), WALL_BLOCK.get(), LARGE_BLOCK.get()).build(null));
    /** A container's loot marks ({@link LootMarks}), on its item and, placed, in its block entity. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<LootMarks>> MARKS = COMPONENTS.registerComponentType("loot",
            builder -> builder.persistent(LootMarks.CODEC).networkSynchronized(LootMarks.STREAM_CODEC));
    public static final Supplier<LootItemConditionType> REGION_CONDITION = CONDITIONS.register("region",
            () -> new LootItemConditionType(RegionLootCondition.CODEC));

    /**
     * The kinds apoc-raid ships as the creative tab lists them, each on its block and in its look (#86, section 5): the
     * kind decides the loot, the look what it looks like; any other pairing works as well.
     */
    public static final List<Shipped> SHIPPED = List.of(
            new Shipped(ApocRaid.id("junk"), BLOCK, ContainerLook.CRATE),
            new Shipped(ApocRaid.id("locker"), BLOCK, ContainerLook.LOCKER),
            new Shipped(ApocRaid.id("supply"), BLOCK, ContainerLook.SUPPLY),
            new Shipped(ApocRaid.id("file_cabinet"), BLOCK, ContainerLook.FILE_CABINET),
            new Shipped(ApocRaid.id("weapon_crate"), BLOCK, ContainerLook.WEAPON_CRATE),
            new Shipped(ApocRaid.id("safe"), BLOCK, ContainerLook.SAFE),
            new Shipped(ApocRaid.id("wreckage"), BLOCK, ContainerLook.WRECKAGE),
            new Shipped(ApocRaid.id("ammo_box"), BLOCK, ContainerLook.AMMO_BOX),
            new Shipped(ApocRaid.id("suitcase"), BLOCK, ContainerLook.SUITCASE),
            new Shipped(ApocRaid.id("sack"), BLOCK, ContainerLook.SACK),
            new Shipped(ApocRaid.id("medical_cabinet"), WALL_BLOCK, ContainerLook.FIRST_AID),
            new Shipped(ApocRaid.id("large_crate"), LARGE_BLOCK, ContainerLook.LARGE_CRATE),
            new Shipped(ApocRaid.id("egg_sac"), BLOCK, ContainerLook.EGG_SAC));

    /** A shipped kind, the block it goes on and its look. */
    public record Shipped(ResourceLocation type, DeferredBlock<? extends SearchContainerBlock> block, ContainerLook look) {
        public ItemStack item() {
            return Loot.item(block.get(), type, look);
        }
    }

    private Loot() {}

    /** Every loot container block: no mining in survival, explosions break it as they break a chest (decided item 29). */
    private static BlockBehaviour.Properties fixture() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1f, 2.5f).sound(SoundType.WOOD).noLootTable();
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        CONDITIONS.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener(Loot::addToCreativeTab);
    }

    /** A loot container item that places a free-standing container of kind {@code type}, in the default look. */
    public static ItemStack item(ResourceLocation type) {
        return item(BLOCK.get(), type, ContainerLook.CRATE);
    }

    /** An item that places {@code block} in {@code look}, of kind {@code type}. */
    public static ItemStack item(SearchContainerBlock block, ResourceLocation type, ContainerLook look) {
        ItemStack stack = new ItemStack(block);
        CompoundTag data = new CompoundTag();
        data.putString("type", type.toString());
        BlockItem.setBlockEntityData(stack, BLOCK_ENTITY.get(), data);
        if (block.lookProperty() != null) stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(block.lookProperty(), look));
        stack.set(DataComponents.ITEM_NAME, ContainerType.name(type));
        return stack;
    }

    /** The look an item places: by its {@code block_state}, else its block's default; null for other items. */
    public static @javax.annotation.Nullable ContainerLook look(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof SearchContainerBlock block)) return null;
        BlockItemStateProperties properties = stack.get(DataComponents.BLOCK_STATE);
        ContainerLook named = properties == null || block.lookProperty() == null ? null : properties.get(block.lookProperty());
        return named != null ? named : block.looks().getFirst();
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            for (Shipped shipped : SHIPPED) event.accept(shipped.item());
        }
    }
}
