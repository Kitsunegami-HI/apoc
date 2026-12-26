package dev.apoc.facility;

import dev.apoc.facility.gas.ToxicGasSourceBlock;
import dev.apoc.facility.gas.ToxicGasSourceBlockEntity;
import dev.apoc.facility.radiation.RadiationSourceBlock;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.safehouse.RepellerBlock;
import dev.apoc.facility.safehouse.SafehouseGateBlock;
import dev.apoc.facility.safehouse.SafehouseGeneratorBlock;
import dev.apoc.facility.safehouse.SafehouseGeneratorBlockEntity;
import dev.apoc.facility.safehouse.SafehouseSounds;
import dev.apoc.facility.security.EmergencyExitButtonBlock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.ReinforcedSecurityGlassBlock;
import dev.apoc.facility.security.ReinforcedVentSealBlock;
import dev.apoc.facility.security.ReinforcedViewportBlock;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.facility.security.SecurityShutterBlock;
import dev.apoc.facility.security.SecurityShutterTopBlock;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registry of Phase-1 restricted-zone enclosure blocks, security doors/shutters, access terminals, the safehouse generator, and the radiation source. */
public final class FacilityBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocFacility.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocFacility.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocFacility.MODID);

    // --- 1. Indestructible double-layer restricted zone suite (7 blocks) -------------------------------------------
    public static final DeferredBlock<Block> REINFORCED_BUNKER_CONCRETE = registerSimple("reinforced_bunker_concrete",
            () -> new Block(indestructible(MapColor.COLOR_GRAY, SoundType.STONE)));
    public static final DeferredBlock<Block> REINFORCED_ARMOR_LINING = registerSimple("reinforced_armor_lining",
            () -> new Block(indestructible(MapColor.COLOR_BLUE, SoundType.METAL)));
    public static final DeferredBlock<Block> REINFORCED_FLOOR_PLATE = registerSimple("reinforced_floor_plate",
            () -> new Block(indestructible(MapColor.METAL, SoundType.METAL)));
    public static final DeferredBlock<Block> REINFORCED_CEILING_BEAM = registerSimple("reinforced_ceiling_beam",
            () -> new Block(indestructible(MapColor.COLOR_GRAY, SoundType.METAL)));
    public static final DeferredBlock<Block> REINFORCED_DOOR_FRAME = registerSimple("reinforced_door_frame",
            () -> new Block(indestructible(MapColor.COLOR_YELLOW, SoundType.METAL)));
    public static final DeferredBlock<ReinforcedViewportBlock> REINFORCED_VIEWPORT = registerSimple("reinforced_viewport",
            () -> new ReinforcedViewportBlock(indestructible(MapColor.NONE, SoundType.GLASS).noOcclusion()));
    public static final DeferredBlock<ReinforcedVentSealBlock> REINFORCED_VENT_SEAL = registerSimple("reinforced_vent_seal",
            () -> new ReinforcedVentSealBlock(indestructible(MapColor.METAL, SoundType.METAL)));

    // --- 1b. Non-military architectural indestructible vault suite (5 blocks; ports, customs, factories, etc.) --------
    public static final DeferredBlock<ReinforcedSecurityGlassBlock> REINFORCED_SECURITY_GLASS = registerSimple("reinforced_security_glass",
            () -> new ReinforcedSecurityGlassBlock(indestructible(MapColor.NONE, SoundType.GLASS)
                    .noOcclusion().isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false)));
    public static final DeferredBlock<Block> REINFORCED_ARCHITECTURAL_WALL = registerSimple("reinforced_architectural_wall",
            () -> new Block(indestructible(MapColor.COLOR_LIGHT_GRAY, SoundType.STONE)));
    public static final DeferredBlock<Block> REINFORCED_ARCHITECTURAL_PANEL = registerSimple("reinforced_architectural_panel",
            () -> new Block(indestructible(MapColor.QUARTZ, SoundType.METAL)));
    public static final DeferredBlock<Block> REINFORCED_ARCHITECTURAL_FLOOR = registerSimple("reinforced_architectural_floor",
            () -> new Block(indestructible(MapColor.COLOR_GRAY, SoundType.STONE)));
    public static final DeferredBlock<Block> REINFORCED_ARCHITECTURAL_CEILING = registerSimple("reinforced_architectural_ceiling",
            () -> new Block(indestructible(MapColor.QUARTZ, SoundType.STONE)));

    // --- 2. Indestructible security doors & terminals (7 blocks) -----------------------------------------------------
    public static final DeferredBlock<SecurityDoorBlock> ARMORY_GRATE_DOOR = registerSimple("armory_grate_door",
            () -> new SecurityDoorBlock(SecurityDoorBlock.Variant.ARMORY_GRATE, indestructible(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<SecurityDoorBlock> VAULT_STEEL_DOOR = registerSimple("vault_steel_door",
            () -> new SecurityDoorBlock(SecurityDoorBlock.Variant.VAULT_STEEL, indestructible(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<SecurityDoorBlock> BLAST_AIRLOCK_DOOR = registerSimple("blast_airlock_door",
            () -> new SecurityDoorBlock(SecurityDoorBlock.Variant.BLAST_AIRLOCK, indestructible(MapColor.COLOR_BLUE, SoundType.NETHERITE_BLOCK).noOcclusion()));
    public static final DeferredBlock<SecurityShutterTopBlock> SECURITY_SHUTTER_TOP = registerSimple("security_shutter_top",
            () -> new SecurityShutterTopBlock(indestructible(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<SecurityShutterBlock> SECURITY_SHUTTER = registerSimple("security_shutter",
            () -> new SecurityShutterBlock(indestructible(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<KeycardReaderBlock> KEYCARD_READER = registerSimple("keycard_reader",
            () -> new KeycardReaderBlock(indestructible(MapColor.COLOR_BLACK, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<EmergencyExitButtonBlock> EMERGENCY_EXIT_BUTTON = registerSimple("emergency_exit_button",
            () -> new EmergencyExitButtonBlock(indestructible(MapColor.COLOR_GREEN, SoundType.METAL).noOcclusion()));

    // --- 3. The safehouse generator (as indestructible, but for mobs) ------------------------------------------------
    public static final DeferredBlock<SafehouseGeneratorBlock> SAFEHOUSE_GENERATOR = registerSimple("safehouse_generator",
            () -> new SafehouseGeneratorBlock(indestructible(MapColor.COLOR_GREEN, SoundType.METAL).noOcclusion()));

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<SafehouseGeneratorBlockEntity>> SAFEHOUSE_GENERATOR_ENTITY = BLOCK_ENTITIES.register(
            "safehouse_generator", () -> BlockEntityType.Builder.of(SafehouseGeneratorBlockEntity::new, SAFEHOUSE_GENERATOR.get()).build(null));

    /** What runs off it: these, and the {@link dev.apoc.facility.military.WireMeshFenceBlock wire mesh fences}. */
    public static final DeferredBlock<SafehouseGateBlock> SAFEHOUSE_GATE = registerSimple("safehouse_gate",
            () -> new SafehouseGateBlock(machine(4.0f).noOcclusion()));
    public static final DeferredBlock<RepellerBlock> INFECTED_REPELLER = registerSimple("infected_repeller",
            () -> new RepellerBlock(machine(3.0f).noOcclusion().lightLevel(state -> state.getValue(RepellerBlock.POWERED) ? 7 : 0)));

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<RepellerBlock.Entity>> INFECTED_REPELLER_ENTITY = BLOCK_ENTITIES.register(
            "infected_repeller", () -> BlockEntityType.Builder.of(RepellerBlock.Entity::new, INFECTED_REPELLER.get()).build(null));

    // --- 4. The radiation source and toxic gas source (seen only by who builds with them) -----------------------------
    public static final DeferredBlock<RadiationSourceBlock> RADIATION_SOURCE = registerSimple("radiation_source",
            () -> new RadiationSourceBlock(indestructible(MapColor.NONE, SoundType.STONE).noCollission().noOcclusion()));

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<RadiationSourceBlockEntity>> RADIATION_SOURCE_ENTITY = BLOCK_ENTITIES.register(
            "radiation_source", () -> BlockEntityType.Builder.of(RadiationSourceBlockEntity::new, RADIATION_SOURCE.get()).build(null));

    public static final DeferredBlock<ToxicGasSourceBlock> TOXIC_GAS_SOURCE = registerSimple("toxic_gas_source",
            () -> new ToxicGasSourceBlock(indestructible(MapColor.NONE, SoundType.STONE).noCollission().noOcclusion()));

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<ToxicGasSourceBlockEntity>> TOXIC_GAS_SOURCE_ENTITY = BLOCK_ENTITIES.register(
            "toxic_gas_source", () -> BlockEntityType.Builder.of(ToxicGasSourceBlockEntity::new, TOXIC_GAS_SOURCE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<SecurityLockBlockEntity>> LOCK_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "security_lock",
            () -> BlockEntityType.Builder.of(
                    SecurityLockBlockEntity::new,
                    ARMORY_GRATE_DOOR.get(),
                    VAULT_STEEL_DOOR.get(),
                    BLAST_AIRLOCK_DOOR.get(),
                    SECURITY_SHUTTER_TOP.get(),
                    KEYCARD_READER.get()).build(null));

    private FacilityBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        SafehouseSounds.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) {
                event.accept(RADIATION_SOURCE.get());
                event.accept(TOXIC_GAS_SOURCE.get());
            }
        });
    }

    private static BlockBehaviour.Properties indestructible(MapColor color, SoundType sound) {
        return BlockBehaviour.Properties.of()
                .mapColor(color)
                .strength(-1.0f, 3600000.0f)
                .sound(sound)
                .pushReaction(PushReaction.BLOCK)
                // Or the director would put infected into the locked rooms, which are enclosed floors like any other.
                .isValidSpawn((state, level, pos, type) -> false)
                .noLootTable();
    }

    private static BlockBehaviour.Properties machine(float hardness) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(hardness, 6.0f).sound(SoundType.METAL)
                .pushReaction(PushReaction.BLOCK).isValidSpawn((state, level, pos, type) -> false).noLootTable();
    }

    private static <T extends Block> DeferredBlock<T> registerSimple(String name, Supplier<T> factory) {
        DeferredBlock<T> block = BLOCKS.register(name, factory);
        DeferredItem<BlockItem> ignored = ITEMS.registerSimpleBlockItem(block);
        return block;
    }
}
