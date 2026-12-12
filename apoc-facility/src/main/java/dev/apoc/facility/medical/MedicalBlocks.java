package dev.apoc.facility.medical;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.military.ContainerPropBlock;
import dev.apoc.facility.military.HeavyBunkerDoorBlock;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.military.TentWallBlock;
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
 * Phase-2 registry for hospital & clinic architecture, quarantine containment & decon tunnel props,
 * Resident Evil style underground cleanroom bio-lab equipment, and searchable medical/file containers.
 */
public final class MedicalBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocFacility.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocFacility.MODID);
    private static final List<DeferredBlock<? extends Block>> TAB_ORDER = new ArrayList<>();

    // --- 1. Hospital & clinic architecture, doors & clinical props (21 IDs) ------------------------------------------
    public static final DeferredBlock<Block> HOSPITAL_DADO_TILE = reg("hospital_dado_tile",
            () -> new Block(material(MapColor.COLOR_CYAN, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<StairBlock> HOSPITAL_DADO_TILE_STAIRS = reg("hospital_dado_tile_stairs",
            () -> new StairBlock(HOSPITAL_DADO_TILE.get().defaultBlockState(),
                    material(MapColor.COLOR_CYAN, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<Block> CLINICAL_TILE = reg("clinical_tile",
            () -> new Block(material(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<StairBlock> CLINICAL_TILE_STAIRS = reg("clinical_tile_stairs",
            () -> new StairBlock(CLINICAL_TILE.get().defaultBlockState(),
                    material(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<SlabBlock> CLINICAL_TILE_SLAB = reg("clinical_tile_slab",
            () -> new SlabBlock(material(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<Block> ACOUSTIC_CEILING_TILE = reg("acoustic_ceiling_tile",
            () -> new Block(material(MapColor.QUARTZ, 1.2f, 3.0f, SoundType.STONE)));
    public static final DeferredBlock<HeavyBunkerDoorBlock> HOSPITAL_SWING_DOOR = reg("hospital_swing_door",
            () -> new HeavyBunkerDoorBlock(prop(MapColor.COLOR_CYAN, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> RECEPTION_COUNTER = reg("reception_counter",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.QUARTZ, 2.0f, 5.0f, SoundType.STONE).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> HOSPITAL_WARD_BED_HEAD = reg("hospital_ward_bed_head",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.HOSPITAL_BED,
                    prop(MapColor.QUARTZ, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> HOSPITAL_WARD_BED_FOOT = reg("hospital_ward_bed_foot",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.HOSPITAL_BED,
                    prop(MapColor.QUARTZ, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> WHEELED_GURNEY = reg("wheeled_gurney",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.GURNEY,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> WHEELCHAIR = reg("wheelchair",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CHAIR,
                    prop(MapColor.METAL, 1.0f, 2.5f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> WAITING_BENCH = reg("waiting_bench",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.MESS_BENCH,
                    prop(MapColor.COLOR_CYAN, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> XRAY_LIGHTBOX = reg("xray_lightbox",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.WALL_BOARD, true, true,
                    flickeringProp(MapColor.QUARTZ, 0.8f, 2.0f, SoundType.GLASS, 9).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> SCRUB_SINK = reg("scrub_sink",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WASHBASIN,
                    prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PassThroughPropBlock> WARD_CURTAIN = reg("ward_curtain",
            () -> new PassThroughPropBlock(HorizontalPropBlock.ShapePreset.THIN_WALL,
                    prop(MapColor.COLOR_LIGHT_BLUE, 0.5f, 1.0f, SoundType.WOOL).noCollission().noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> MORGUE_LOCKER = reg("morgue_locker",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.METAL, 3.0f, 8.0f, SoundType.METAL)));
    public static final DeferredBlock<HospitalSignBlock> HOSPITAL_WAYFINDING_SIGN = reg("hospital_wayfinding_sign",
            () -> new HospitalSignBlock(prop(MapColor.COLOR_CYAN, 0.5f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> AMBULANCE_FRONT = reg("ambulance_front",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.QUARTZ, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> AMBULANCE_MIDDLE = reg("ambulance_middle",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.QUARTZ, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> AMBULANCE_REAR = reg("ambulance_rear",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.QUARTZ, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));

    // --- 2. Quarantine-wrapped building & decon tunnel kit (10 IDs) -------------------------------------------------
    public static final DeferredBlock<TentWallBlock> QUARANTINE_TARP = reg("quarantine_tarp",
            () -> new TentWallBlock(prop(MapColor.COLOR_YELLOW, 0.8f, 1.5f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> QUARANTINE_TARP_ROOF = reg("quarantine_tarp_roof",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TENT_ROOF,
                    prop(MapColor.COLOR_YELLOW, 0.8f, 1.5f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BIOHAZARD_BANNER_TARP = reg("biohazard_banner_tarp",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.THIN_WALL,
                    prop(MapColor.COLOR_YELLOW, 0.8f, 1.5f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<SteelScaffoldingBlock> STEEL_SCAFFOLDING = reg("steel_scaffolding",
            () -> new SteelScaffoldingBlock(prop(MapColor.METAL, 2.0f, 5.0f, SoundType.SCAFFOLDING).noOcclusion()));
    public static final DeferredBlock<PassThroughPropBlock> DECON_SHOWER_FRAME = reg("decon_shower_frame",
            () -> new PassThroughPropBlock(HorizontalPropBlock.ShapePreset.DECON_ARCH,
                    prop(MapColor.COLOR_YELLOW, 1.8f, 4.0f, SoundType.METAL).noCollission().noOcclusion()));
    public static final DeferredBlock<PassThroughPropBlock> QUARANTINE_STRIP_CURTAIN = reg("quarantine_strip_curtain",
            () -> new PassThroughPropBlock(HorizontalPropBlock.ShapePreset.THIN_WALL,
                    prop(MapColor.COLOR_YELLOW, 0.6f, 1.0f, SoundType.WOOL).noCollission().noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> HEPA_AIR_SCRUBBER = reg("hepa_air_scrubber",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.GENERATOR, false, true,
                    litProp(MapColor.COLOR_YELLOW, 2.5f, 6.0f, SoundType.METAL, 3).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> RETRACTABLE_BELT_POST = reg("retractable_belt_post",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WARNING_POST,
                    prop(MapColor.COLOR_YELLOW, 0.8f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> CAUTION_A_FRAME = reg("caution_a_frame",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.A_FRAME,
                    prop(MapColor.COLOR_YELLOW, 0.6f, 1.5f, SoundType.STONE).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> QUARANTINE_NOTICE_BOARD = reg("quarantine_notice_board",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WALL_BOARD, true,
                    prop(MapColor.COLOR_YELLOW, 1.0f, 2.0f, SoundType.METAL).noOcclusion()));

    // --- 3. Resident Evil underground bio-laboratory cleanroom kit (11 IDs) ------------------------------------------
    public static final DeferredBlock<Block> CLEANROOM_WALL_PANEL = reg("cleanroom_wall_panel",
            () -> new Block(material(MapColor.QUARTZ, 3.5f, 9.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> CLEANROOM_DADO_PANEL = reg("cleanroom_dado_panel",
            () -> new Block(material(MapColor.QUARTZ, 3.5f, 9.0f, SoundType.METAL)));
    public static final DeferredBlock<Block> CLEANROOM_FLOOR_TILE = reg("cleanroom_floor_tile",
            () -> new Block(material(MapColor.QUARTZ, 3.5f, 9.0f, SoundType.STONE)));
    public static final DeferredBlock<PowerStateBlock> CLEANROOM_LIGHT_PANEL = reg("cleanroom_light_panel",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.CEILING_PANEL, false, true,
                    flickeringProp(MapColor.QUARTZ, 0.6f, 2.0f, SoundType.GLASS, 15).noOcclusion()));
    public static final DeferredBlock<BulkheadDoorBlock.TwoByThree> CLEANROOM_AIRLOCK_DOOR = reg("cleanroom_airlock_door",
            () -> new BulkheadDoorBlock.TwoByThree(bulkheadDoor(MapColor.QUARTZ)));
    public static final DeferredBlock<BioSpecimenTankBlock> BIO_SPECIMEN_TANK = reg("bio_specimen_tank",
            () -> new BioSpecimenTankBlock(
                    flickeringProp(MapColor.COLOR_CYAN, 2.0f, 5.0f, SoundType.GLASS, 13)
                            .noOcclusion()
                            .pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<PowerStateBlock> BIOSAFETY_CABINET = reg("biosafety_cabinet",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.LOCKER, false, true,
                    litProp(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.METAL, 8).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> BIO_INCUBATOR = reg("bio_incubator",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.LOCKER, false, true,
                    litProp(MapColor.QUARTZ, 2.0f, 5.0f, SoundType.METAL, 5).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> LAB_CENTRIFUGE = reg("lab_centrifuge",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CONSOLE,
                    prop(MapColor.QUARTZ, 1.5f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> LAB_MICROSCOPE_SET = reg("lab_microscope_set",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.VITAL_MONITOR,
                    prop(MapColor.QUARTZ, 1.0f, 2.5f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> CRYO_DEWAR = reg("cryo_dewar",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.BARREL,
                    prop(MapColor.METAL, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));

    // --- 4. Searchable medical & file containers + overrun horror props (7 IDs) --------------------------------------
    public static final DeferredBlock<IndustrialShelfBlock> PHARMACY_GLASS_CABINET = reg("pharmacy_glass_cabinet",
            () -> new IndustrialShelfBlock(prop(MapColor.QUARTZ, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> MEDICAL_REFRIGERATOR = reg("medical_refrigerator",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.QUARTZ, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> CRASH_CART = reg("crash_cart",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.COLOR_RED, 1.8f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> MEDICAL_FILE_CABINET = reg("medical_file_cabinet",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.METAL, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BODY_BAG = reg("body_bag",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.SLEEPING_BAG,
                    prop(MapColor.COLOR_BLACK, 0.6f, 1.5f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BIOHAZARD_BIN = reg("biohazard_bin",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.BARREL,
                    prop(MapColor.COLOR_YELLOW, 1.0f, 2.5f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<BloodDecalBlock> BLOOD_DECAL = reg("blood_decal",
            () -> new BloodDecalBlock(decalProp()));

    private MedicalBlocks() {}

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

    private static BlockBehaviour.Properties bulkheadDoor(MapColor color) {
        return prop(color, 5.0f, 16.0f, SoundType.NETHERITE_BLOCK).noOcclusion().pushReaction(PushReaction.DESTROY);
    }

    private static BlockBehaviour.Properties litProp(
            MapColor color, float hardness, float blast, SoundType sound, int lightLevel) {
        return prop(color, hardness, blast, sound)
                .lightLevel(s -> s.getValue(PowerState.STATE) == PowerState.ON ? lightLevel : 0);
    }

    private static BlockBehaviour.Properties flickeringProp(
            MapColor color, float hardness, float blast, SoundType sound, int lightLevel) {
        return prop(color, hardness, blast, sound)
                .lightLevel(s -> s.getValue(PowerState.STATE) == PowerState.OFF ? 0 : lightLevel);
    }

    private static BlockBehaviour.Properties decalProp() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.NONE)
                .noCollission()
                .replaceable()
                .noLootTable()
                .instabreak()
                .noOcclusion();
    }

    private static <T extends Block> DeferredBlock<T> reg(String name, Supplier<T> factory) {
        DeferredBlock<T> block = BLOCKS.register(name, factory);
        DeferredItem<BlockItem> ignored = ITEMS.registerSimpleBlockItem(block);
        TAB_ORDER.add(block);
        return block;
    }
}
