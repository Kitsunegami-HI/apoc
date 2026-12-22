package dev.apoc.facility.commercial;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.medical.PassThroughPropBlock;
import dev.apoc.facility.military.ContainerPropBlock;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.military.WireMeshFenceBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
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
 * Phase-3 registry for mega-mall architecture, parking garage roadwork, retail shelves/coolers/safes,
 * commercial corridor props, and multi-cell civilian/logistics vehicle wrecks (36 blocks).
 */
public final class CommercialBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocFacility.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocFacility.MODID);
    private static final List<DeferredBlock<? extends Block>> TAB_ORDER = new ArrayList<>();

    // --- 1. Architecture, facades & parking garage (15 IDs) ----------------------------------------------------------
    public static final DeferredBlock<Block> MALL_TERRAZZO_TILE = reg("mall_terrazzo_tile",
            () -> new Block(material(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<StairBlock> MALL_TERRAZZO_STAIRS = reg("mall_terrazzo_stairs",
            () -> new StairBlock(MALL_TERRAZZO_TILE.get().defaultBlockState(),
                    material(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<SlabBlock> MALL_TERRAZZO_SLAB = reg("mall_terrazzo_slab",
            () -> new SlabBlock(material(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<Block> ASPHALT_ROAD = reg("asphalt_road",
            () -> new Block(material(MapColor.COLOR_BLACK, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<DirectionalFullBlock> ASPHALT_YELLOW_LINE = reg("asphalt_yellow_line",
            () -> new DirectionalFullBlock(material(MapColor.COLOR_BLACK, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<Block> PARKING_BUMPER_COLUMN = reg("parking_bumper_column",
            () -> new Block(material(MapColor.COLOR_YELLOW, 3.5f, 9.0f, SoundType.STONE)));
    public static final DeferredBlock<Block> MALL_CLADDING_IVORY = reg("mall_cladding_ivory",
            () -> new Block(material(MapColor.QUARTZ, 2.8f, 7.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> MALL_CLADDING_BLUE = reg("mall_cladding_blue",
            () -> new Block(material(MapColor.COLOR_BLUE, 2.8f, 7.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> MALL_CLADDING_YELLOW = reg("mall_cladding_yellow",
            () -> new Block(material(MapColor.COLOR_YELLOW, 2.8f, 7.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> MALL_CLADDING_RED = reg("mall_cladding_red",
            () -> new Block(material(MapColor.COLOR_RED, 2.8f, 7.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> MALL_CLADDING_GREEN = reg("mall_cladding_green",
            () -> new Block(material(MapColor.COLOR_GREEN, 2.8f, 7.0f, SoundType.METAL)));
    public static final DeferredBlock<HorizontalPropBlock> MALL_GLASS_RAILING = reg("mall_glass_railing",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CATWALK_RAILING,
                    prop(MapColor.COLOR_LIGHT_BLUE, 1.2f, 3.0f, SoundType.GLASS).noOcclusion()));
    public static final DeferredBlock<WireMeshFenceBlock> MALL_STOREFRONT_GLASS = reg("mall_storefront_glass",
            () -> new WireMeshFenceBlock(prop(MapColor.COLOR_LIGHT_BLUE, 1.5f, 3.0f, SoundType.GLASS).noOcclusion()));
    public static final DeferredBlock<StairBlock> ESCALATOR_STAIRS = reg("escalator_stairs",
            () -> new StairBlock(MALL_TERRAZZO_TILE.get().defaultBlockState(),
                    material(MapColor.METAL, 2.8f, 7.0f, SoundType.METAL)));
    public static final DeferredBlock<PowerStateBlock> MALL_CEILING_LIGHT = reg("mall_ceiling_light",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.CEILING_PANEL, false, true,
                    flickeringProp(MapColor.QUARTZ, 0.6f, 2.0f, SoundType.GLASS, 15).noOcclusion()));

    // --- 2. Searchable commercial containers (9 IDs) -----------------------------------------------------------------
    public static final DeferredBlock<IndustrialShelfBlock> SUPERMARKET_SHELF = reg("supermarket_shelf",
            () -> new IndustrialShelfBlock(prop(MapColor.COLOR_RED, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<IndustrialShelfBlock> HARDWARE_SHELF = reg("hardware_shelf",
            () -> new IndustrialShelfBlock(prop(MapColor.COLOR_ORANGE, 2.2f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<IndustrialShelfBlock> ELECTRONICS_SHELF = reg("electronics_shelf",
            () -> new IndustrialShelfBlock(prop(MapColor.COLOR_LIGHT_BLUE, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<LitContainerPropBlock> DISPLAY_COOLER = reg("display_cooler",
            () -> new LitContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER, false, true,
                    flickeringProp(MapColor.QUARTZ, 2.2f, 5.0f, SoundType.METAL, 10).noOcclusion()));
    public static final DeferredBlock<LitContainerPropBlock> VENDING_MACHINE = reg("vending_machine",
            () -> new LitContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER, false, true,
                    flickeringProp(MapColor.COLOR_RED, 2.5f, 6.0f, SoundType.METAL, 10).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> CHEST_FREEZER = reg("chest_freezer",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.QUARTZ, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> CASH_REGISTER_COUNTER = reg("cash_register_counter",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.COLOR_GRAY, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> COMMERCIAL_SAFE = reg("commercial_safe",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.AMMO_CRATE,
                    prop(MapColor.COLOR_BLACK, 4.0f, 12.0f, SoundType.NETHERITE_BLOCK).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> PALLET_CARGO = reg("pallet_cargo",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.WOOD, 2.0f, 5.0f, SoundType.WOOD).noOcclusion()));

    // --- 3. Retail & mall props (10 IDs) -----------------------------------------------------------------------------
    public static final DeferredBlock<HorizontalPropBlock> SHOPPING_CART = reg("shopping_cart",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.GURNEY,
                    prop(MapColor.METAL, 1.2f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> PALLET_JACK = reg("pallet_jack",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.LOW_FRAME,
                    prop(MapColor.COLOR_YELLOW, 1.8f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PassThroughPropBlock> SECURITY_EAS_GATE = reg("security_eas_gate",
            () -> new PassThroughPropBlock(HorizontalPropBlock.ShapePreset.THIN_WALL,
                    prop(MapColor.QUARTZ, 1.2f, 3.0f, SoundType.METAL).noCollission().noOcclusion()));
    public static final DeferredBlock<MallSignBlock> MALL_WAYFINDING_SIGN = reg("mall_wayfinding_sign",
            () -> new MallSignBlock(prop(MapColor.COLOR_BLUE, 0.6f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> MALL_NEON_SIGN = reg("mall_neon_sign",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.WALL_BOARD, true, true,
                    flickeringProp(MapColor.COLOR_MAGENTA, 0.6f, 2.0f, SoundType.GLASS, 11).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> DISPLAY_SHOWCASE = reg("display_showcase",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.COLOR_LIGHT_BLUE, 1.5f, 3.5f, SoundType.GLASS).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> CLOTHING_RACK = reg("clothing_rack",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.ARMOR_STAND,
                    prop(MapColor.METAL, 1.0f, 2.5f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FOOD_COURT_TABLE = reg("food_court_table",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.WOOD, 1.2f, 3.0f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> ATM_KIOSK = reg("atm_kiosk",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.LOCKER, false, true,
                    flickeringProp(MapColor.COLOR_BLUE, 3.5f, 9.0f, SoundType.METAL, 7).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> MALL_TRASH_BIN = reg("mall_trash_bin",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.BARREL,
                    prop(MapColor.METAL, 1.0f, 2.5f, SoundType.METAL).noOcclusion()));

    // --- 4. Multi-cell wrecked vehicles (2 IDs) ----------------------------------------------------------------------
    public static final DeferredBlock<SedanWreckBlock> SEDAN_WRECK = reg("sedan_wreck",
            () -> new SedanWreckBlock(prop(MapColor.COLOR_BLUE, 3.0f, 8.0f, SoundType.METAL).noOcclusion().forceSolidOn()
                    .pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<BoxTruckWreckBlock> BOX_TRUCK_WRECK = reg("box_truck_wreck",
            () -> new BoxTruckWreckBlock(prop(MapColor.QUARTZ, 3.0f, 8.0f, SoundType.METAL).noOcclusion().forceSolidOn()
                    .pushReaction(PushReaction.BLOCK)));

    private CommercialBlocks() {}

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
