package dev.apoc.facility.coastal;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.commercial.DirectionalFullBlock;
import dev.apoc.facility.military.ContainerPropBlock;
import dev.apoc.facility.military.HeavyBunkerDoorBlock;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Phase-4 coastal, port, fishing-village, and reusable factory block kit (36 blocks):
 * shipping container walls & doors, pier masonry/timber, maritime props, lighthouse beacon,
 * industrial & mixed-cargo containers, and multi-cell forklift / fishing-skiff wrecks.
 */
public final class CoastalBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocFacility.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocFacility.MODID);
    private static final List<DeferredBlock<? extends Block>> TAB_ORDER = new ArrayList<>();

    // --- 1. Shipping containers, pier & industrial structure (14 IDs) -----------------------------------------------
    public static final DeferredBlock<Block> SHIPPING_CONTAINER_RED = reg("shipping_container_red",
            () -> new Block(material(MapColor.COLOR_RED, 3.5f, 10.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> SHIPPING_CONTAINER_BLUE = reg("shipping_container_blue",
            () -> new Block(material(MapColor.COLOR_BLUE, 3.5f, 10.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> SHIPPING_CONTAINER_GREEN = reg("shipping_container_green",
            () -> new Block(material(MapColor.COLOR_GREEN, 3.5f, 10.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> SHIPPING_CONTAINER_YELLOW = reg("shipping_container_yellow",
            () -> new Block(material(MapColor.COLOR_YELLOW, 3.5f, 10.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> SHIPPING_CONTAINER_ROOF = reg("shipping_container_roof",
            () -> new Block(material(MapColor.METAL, 3.5f, 10.0f, SoundType.METAL)));
    public static final DeferredBlock<HeavyBunkerDoorBlock> SHIPPING_CONTAINER_DOOR = reg("shipping_container_door",
            () -> new HeavyBunkerDoorBlock(prop(MapColor.METAL, 3.5f, 10.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<Block> QUAY_CONCRETE = reg("quay_concrete",
            () -> new Block(material(MapColor.STONE, 3.5f, 10.0f, SoundType.STONE)));
    public static final DeferredBlock<StairBlock> QUAY_CONCRETE_STAIRS = reg("quay_concrete_stairs",
            () -> new StairBlock(QUAY_CONCRETE.get().defaultBlockState(),
                    material(MapColor.STONE, 3.5f, 10.0f, SoundType.STONE)));
    public static final DeferredBlock<SlabBlock> QUAY_CONCRETE_SLAB = reg("quay_concrete_slab",
            () -> new SlabBlock(material(MapColor.STONE, 3.5f, 10.0f, SoundType.STONE)));
    public static final DeferredBlock<DirectionalFullBlock> QUAY_HAZARD_CURB = reg("quay_hazard_curb",
            () -> new DirectionalFullBlock(material(MapColor.COLOR_YELLOW, 3.5f, 10.0f, SoundType.STONE)));
    public static final DeferredBlock<Block> PIER_TIMBER_PLANKS = reg("pier_timber_planks",
            () -> new Block(material(MapColor.WOOD, 2.0f, 4.0f, SoundType.WOOD)));
    public static final DeferredBlock<SlabBlock> PIER_TIMBER_SLAB = reg("pier_timber_slab",
            () -> new SlabBlock(material(MapColor.WOOD, 2.0f, 4.0f, SoundType.WOOD)));
    public static final DeferredBlock<RotatedPillarBlock> PIER_PILING = reg("pier_piling",
            () -> new RotatedPillarBlock(material(MapColor.COLOR_BROWN, 2.5f, 6.0f, SoundType.WOOD).noOcclusion()));   // its edges are bevelled: what it stands on shows
    public static final DeferredBlock<Block> GANTRY_STEEL_TRUSS = reg("gantry_steel_truss",
            () -> new Block(prop(MapColor.COLOR_ORANGE, 3.5f, 10.0f, SoundType.METAL).noOcclusion()));

    // --- 2. Maritime, fishing-village & industrial props (11 IDs) ---------------------------------------------------
    public static final DeferredBlock<HorizontalPropBlock> MOORING_BOLLARD = reg("mooring_bollard",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.BARREL,
                    prop(MapColor.COLOR_BLACK, 3.5f, 9.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> DOCK_RUBBER_FENDER = reg("dock_rubber_fender",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WALL_PLATE, true,
                    prop(MapColor.COLOR_BLACK, 2.5f, 6.0f, SoundType.STONE).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> COILED_MOORING_ROPE = reg("coiled_mooring_rope",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.PALLET,
                    prop(MapColor.SAND, 1.0f, 2.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> LIFE_RING_CABINET = reg("life_ring_cabinet",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WALL_SIGN, true,
                    prop(MapColor.COLOR_ORANGE, 1.0f, 2.5f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FISH_DRYING_RACK = reg("fish_drying_rack",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.THIN_WALL,
                    prop(MapColor.WOOD, 1.0f, 2.0f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FISHING_NET_PILE = reg("fishing_net_pile",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.PALLET,
                    prop(MapColor.COLOR_GREEN, 0.8f, 1.5f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> LIGHTHOUSE_BEACON_LAMP = reg("lighthouse_beacon_lamp",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.FULL, false, true,
                    flickeringProp(MapColor.COLOR_YELLOW, 2.0f, 5.0f, SoundType.GLASS, 15).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> PORT_WARNING_STROBE = reg("port_warning_strobe",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.BEACON, true, true,
                    flickeringProp(MapColor.COLOR_ORANGE, 0.8f, 2.5f, SoundType.GLASS, 11).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> DOCK_CARGO_WINCH = reg("dock_cargo_winch",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.GENERATOR,
                    prop(MapColor.COLOR_BLUE, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FUEL_PIPE_MANIFOLD = reg("fuel_pipe_manifold",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CONDUIT,
                    prop(MapColor.COLOR_ORANGE, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PortSignBlock> PORT_WAYFINDING_SIGN = reg("port_wayfinding_sign",
            () -> new PortSignBlock(prop(MapColor.COLOR_BLUE, 0.6f, 2.0f, SoundType.METAL).noOcclusion()));

    // --- 3. Industrial & mixed-cargo searchable containers (9 IDs) --------------------------------------------------
    public static final DeferredBlock<ContainerPropBlock> INDUSTRIAL_TOOLBOX = reg("industrial_toolbox",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FOOTLOCKER,
                    prop(MapColor.COLOR_RED, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> MECHANICAL_PARTS_CRATE = reg("mechanical_parts_crate",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.AMMO_CRATE,
                    prop(MapColor.COLOR_GRAY, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> MARINE_JUNCTION_CABINET = reg("marine_junction_cabinet",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.COLOR_LIGHT_GRAY, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> SHIPPING_CRATE = reg("shipping_crate",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.WOOD, 2.0f, 5.0f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> EXPORT_SUPPLY_PALLET = reg("export_supply_pallet",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.COLOR_BLUE, 2.0f, 5.0f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<IndustrialShelfBlock> CARGO_RACK = reg("cargo_rack",
            () -> new IndustrialShelfBlock(prop(MapColor.COLOR_ORANGE, 2.2f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> CREW_LOCKER = reg("crew_locker",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.COLOR_BLUE, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> CUSTOMS_FILE_CABINET = reg("customs_file_cabinet",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.COLOR_GRAY, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> CONTRABAND_CASE = reg("contraband_case",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.TRANSIT_CASE,
                    prop(MapColor.COLOR_BLACK, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));

    // --- 4. Multi-cell coastal/industrial wrecks (2 IDs) ------------------------------------------------------------
    public static final DeferredBlock<ForkliftWreckBlock> FORKLIFT_WRECK = reg("forklift_wreck",
            () -> new ForkliftWreckBlock(prop(MapColor.COLOR_YELLOW, 3.0f, 8.0f, SoundType.METAL).noOcclusion().forceSolidOn()
                    .pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<FishingSkiffWreckBlock> FISHING_SKIFF_WRECK = reg("fishing_skiff_wreck",
            () -> new FishingSkiffWreckBlock(prop(MapColor.WOOD, 2.5f, 6.0f, SoundType.WOOD).noOcclusion().forceSolidOn()
                    .pushReaction(PushReaction.BLOCK)));

    private CoastalBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
    }

    public static void acceptAll(CreativeModeTab.Output output) {
        for (DeferredBlock<?> block : TAB_ORDER) {
            output.accept(block.get());
        }
    }

    public static List<Block> allBlocks() {
        return TAB_ORDER.stream().<Block>map(DeferredBlock::get).toList();
    }

    private static BlockBehaviour.Properties material(MapColor color, float hardness, float blast, SoundType sound) {
        return BlockBehaviour.Properties.of()
                .mapColor(color)
                .strength(hardness, blast)
                .sound(sound)
                .noLootTable();
    }

    private static BlockBehaviour.Properties prop(MapColor color, float hardness, float blast, SoundType sound) {
        return material(color, hardness, blast, sound).isValidSpawn((state, level, pos, type) -> false);
    }

    private static BlockBehaviour.Properties flickeringProp(
            MapColor color, float hardness, float blast, SoundType sound, int lightLevel) {
        return prop(color, hardness, blast, sound)
                .lightLevel(s -> s.getValue(PowerState.STATE) == PowerState.OFF ? 0 : lightLevel);
    }

    private static <T extends Block> DeferredBlock<T> reg(String name, Supplier<T> factory) {
        DeferredBlock<T> block = BLOCKS.register(name, factory);
        DeferredItem<BlockItem> ignored = ITEMS.registerSimpleBlockItem(block);
        TAB_ORDER.add(block);
        return block;
    }
}
