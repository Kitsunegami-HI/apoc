package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registry and event wiring for Batch 1–3 tactical ordnance items, shields, charges, traps, glowsticks, recon gadgets,
 * projectiles, and hazard zones in {@code apoc_gear}.
 */
public final class Ordnance {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocGear.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocGear.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ApocGear.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocGear.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ApocGear.MODID);

    // --- Blocks -------------------------------------------------------------------------------------------------------------

    public static final DeferredBlock<C2ChargeBlock> C2_CHARGE_BLOCK = BLOCKS.registerBlock("c2_charge",
            C2ChargeBlock::new, BlockBehaviour.Properties.of().strength(0.3F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<C4ChargeBlock> C4_CHARGE_BLOCK = BLOCKS.registerBlock("c4_charge",
            C4ChargeBlock::new, BlockBehaviour.Properties.of().strength(0.3F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<ClaymoreBlock> CLAYMORE_BLOCK = BLOCKS.registerBlock("claymore",
            ClaymoreBlock::new, BlockBehaviour.Properties.of().strength(0.3F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<TripwireTrapBlock> TRIPWIRE_TRAP_BLOCK = BLOCKS.registerBlock("tripwire_trap",
            TripwireTrapBlock::new, BlockBehaviour.Properties.of().strength(0.15F).noOcclusion().noCollission().sound(SoundType.CHAIN));

    public static final DeferredBlock<GlowStickBlock> CHEMLIGHT_GREEN_BLOCK = glowBlock(GlowStickBlock.GlowKind.GREEN);
    public static final DeferredBlock<GlowStickBlock> CHEMLIGHT_RED_BLOCK = glowBlock(GlowStickBlock.GlowKind.RED);
    public static final DeferredBlock<GlowStickBlock> CHEMLIGHT_BLUE_BLOCK = glowBlock(GlowStickBlock.GlowKind.BLUE);
    public static final DeferredBlock<GlowStickBlock> CHEMLIGHT_IR_BLOCK = glowBlock(GlowStickBlock.GlowKind.IR);
    public static final DeferredBlock<GlowStickBlock> ROAD_FLARE_BLOCK = glowBlock(GlowStickBlock.GlowKind.FLARE);

    public static final DeferredBlock<DeployableShieldBlock> DEPLOYABLE_SHIELD_BLOCK = BLOCKS.registerBlock("deployable_shield",
            DeployableShieldBlock::new, BlockBehaviour.Properties.of().strength(2.5F, 18.0F).noOcclusion().sound(SoundType.METAL));
    public static final DeferredBlock<PressureMineBlock> PRESSURE_MINE_BLOCK = BLOCKS.registerBlock("pressure_mine",
            PressureMineBlock::new, BlockBehaviour.Properties.of().strength(0.25F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<BouncingBettyBlock> BOUNCING_BETTY_BLOCK = BLOCKS.registerBlock("bouncing_betty",
            BouncingBettyBlock::new, BlockBehaviour.Properties.of().strength(0.3F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<DoorBoobyTrapBlock> DOOR_BOOBY_TRAP_BLOCK = BLOCKS.registerBlock("door_booby_trap",
            DoorBoobyTrapBlock::new, BlockBehaviour.Properties.of().strength(0.2F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<SlamMineBlock> SLAM_MINE_BLOCK = BLOCKS.registerBlock("slam_mine",
            SlamMineBlock::new, BlockBehaviour.Properties.of().strength(0.3F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<IedChargeBlock> IED_CHARGE_BLOCK = BLOCKS.registerBlock("ied_charge",
            IedChargeBlock::new, BlockBehaviour.Properties.of().strength(0.5F).noOcclusion().sound(SoundType.METAL));
    public static final DeferredBlock<ConcertinaWireBlock> CONCERTINA_WIRE_BLOCK = BLOCKS.registerBlock("concertina_wire",
            ConcertinaWireBlock::new, BlockBehaviour.Properties.of().strength(1.2F).noOcclusion().noCollission().sound(SoundType.CHAIN));
    public static final DeferredBlock<BearTrapBlock> BEAR_TRAP_BLOCK = BLOCKS.registerBlock("bear_trap",
            BearTrapBlock::new, BlockBehaviour.Properties.of().strength(0.5F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<LaserTripAlarmBlock> LASER_TRIP_ALARM_BLOCK = BLOCKS.registerBlock("laser_trip_alarm",
            LaserTripAlarmBlock::new, BlockBehaviour.Properties.of().strength(0.2F).noOcclusion().noCollission().sound(SoundType.METAL));
    public static final DeferredBlock<MotionSensorBeaconBlock> MOTION_SENSOR_BEACON_BLOCK = BLOCKS.registerBlock("motion_sensor_beacon",
            MotionSensorBeaconBlock::new, BlockBehaviour.Properties.of().strength(0.3F).noOcclusion().noCollission().sound(SoundType.METAL));

    // --- Block Entities -----------------------------------------------------------------------------------------------------

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PlacedChargeBlockEntity>> PLACED_CHARGE_BE =
            BLOCK_ENTITIES.register("placed_charge", () -> BlockEntityType.Builder.of(
                    PlacedChargeBlockEntity::new, C2_CHARGE_BLOCK.get(), C4_CHARGE_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ClaymoreBlockEntity>> CLAYMORE_BE =
            BLOCK_ENTITIES.register("claymore", () -> BlockEntityType.Builder.of(
                    ClaymoreBlockEntity::new, CLAYMORE_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TripwireTrapBlockEntity>> TRIPWIRE_TRAP_BE =
            BLOCK_ENTITIES.register("tripwire_trap", () -> BlockEntityType.Builder.of(
                    TripwireTrapBlockEntity::new, TRIPWIRE_TRAP_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GlowStickBlockEntity>> GLOW_STICK_BE =
            BLOCK_ENTITIES.register("glow_stick", () -> BlockEntityType.Builder.of(
                    GlowStickBlockEntity::new, ROAD_FLARE_BLOCK.get(), CHEMLIGHT_IR_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DeployableShieldBlockEntity>> DEPLOYABLE_SHIELD_BE =
            BLOCK_ENTITIES.register("deployable_shield", () -> BlockEntityType.Builder.of(
                    DeployableShieldBlockEntity::new, DEPLOYABLE_SHIELD_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PressureMineBlockEntity>> PRESSURE_MINE_BE =
            BLOCK_ENTITIES.register("pressure_mine", () -> BlockEntityType.Builder.of(
                    PressureMineBlockEntity::new, PRESSURE_MINE_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BouncingBettyBlockEntity>> BOUNCING_BETTY_BE =
            BLOCK_ENTITIES.register("bouncing_betty", () -> BlockEntityType.Builder.of(
                    BouncingBettyBlockEntity::new, BOUNCING_BETTY_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DoorBoobyTrapBlockEntity>> DOOR_BOOBY_TRAP_BE =
            BLOCK_ENTITIES.register("door_booby_trap", () -> BlockEntityType.Builder.of(
                    DoorBoobyTrapBlockEntity::new, DOOR_BOOBY_TRAP_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SlamMineBlockEntity>> SLAM_MINE_BE =
            BLOCK_ENTITIES.register("slam_mine", () -> BlockEntityType.Builder.of(
                    SlamMineBlockEntity::new, SLAM_MINE_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<IedChargeBlockEntity>> IED_CHARGE_BE =
            BLOCK_ENTITIES.register("ied_charge", () -> BlockEntityType.Builder.of(
                    IedChargeBlockEntity::new, IED_CHARGE_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BearTrapBlockEntity>> BEAR_TRAP_BE =
            BLOCK_ENTITIES.register("bear_trap", () -> BlockEntityType.Builder.of(
                    BearTrapBlockEntity::new, BEAR_TRAP_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LaserTripAlarmBlockEntity>> LASER_TRIP_ALARM_BE =
            BLOCK_ENTITIES.register("laser_trip_alarm", () -> BlockEntityType.Builder.of(
                    LaserTripAlarmBlockEntity::new, LASER_TRIP_ALARM_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MotionSensorBeaconBlockEntity>> MOTION_SENSOR_BEACON_BE =
            BLOCK_ENTITIES.register("motion_sensor_beacon", () -> BlockEntityType.Builder.of(
                    MotionSensorBeaconBlockEntity::new, MOTION_SENSOR_BEACON_BLOCK.get()).build(null));

    // --- Entities -----------------------------------------------------------------------------------------------------------

    public static final DeferredHolder<EntityType<?>, EntityType<ThrownOrdnanceEntity>> THROWN_ORDNANCE =
            ENTITIES.register("thrown_ordnance", () -> EntityType.Builder.<ThrownOrdnanceEntity>of(
                    ThrownOrdnanceEntity::new, MobCategory.MISC)
                    .sized(0.28F, 0.28F)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .build("thrown_ordnance"));

    public static final DeferredHolder<EntityType<?>, EntityType<ThrownGlowStickEntity>> THROWN_GLOW_STICK =
            ENTITIES.register("thrown_glow_stick", () -> EntityType.Builder.<ThrownGlowStickEntity>of(
                    ThrownGlowStickEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F)
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .build("thrown_glow_stick"));

    public static final DeferredHolder<EntityType<?>, EntityType<HazardZoneEntity>> HAZARD_ZONE =
            ENTITIES.register("hazard_zone", () -> EntityType.Builder.<HazardZoneEntity>of(
                    HazardZoneEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(8)
                    .updateInterval(10)
                    .fireImmune()
                    .build("hazard_zone"));

    // --- Batch 1 Items ------------------------------------------------------------------------------------------------------

    public static final DeferredItem<ThrowableOrdnanceItem> M67_GRENADE = throwable(OrdnanceSpec.M67, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> F1_GRENADE = throwable(OrdnanceSpec.F1, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> RGD5_GRENADE = throwable(OrdnanceSpec.RGD5, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> RGN_GRENADE = throwable(OrdnanceSpec.RGN, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> VOG25_GRENADE = throwable(OrdnanceSpec.VOG25, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> MOLOTOV = throwable(OrdnanceSpec.MOLOTOV, 2);
    public static final DeferredItem<ThrowableOrdnanceItem> AN_M14_THERMITE = throwable(OrdnanceSpec.THERMITE, 2);

    public static final DeferredItem<OrdnanceBlockItem> C2_CHARGE = ITEMS.registerItem("c2_charge",
            p -> new OrdnanceBlockItem(C2_CHARGE_BLOCK.get(), p.stacksTo(2), true));
    public static final DeferredItem<OrdnanceBlockItem> C4_CHARGE = ITEMS.registerItem("c4_charge",
            p -> new OrdnanceBlockItem(C4_CHARGE_BLOCK.get(), p.stacksTo(2), true));
    public static final DeferredItem<M57DetonatorItem> M57_DETONATOR = ITEMS.registerItem("m57_detonator",
            M57DetonatorItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<OrdnanceBlockItem> CLAYMORE = ITEMS.registerItem("claymore",
            p -> new OrdnanceBlockItem(CLAYMORE_BLOCK.get(), p.stacksTo(2), true));
    public static final DeferredItem<OrdnanceBlockItem> TRIPWIRE_TRAP = ITEMS.registerItem("tripwire_trap",
            p -> new OrdnanceBlockItem(TRIPWIRE_TRAP_BLOCK.get(), p.stacksTo(8), false));

    // --- Batch 2 Items: Non-Lethal, Smokes, Chemlights & Recon --------------------------------------------------------------

    public static final DeferredItem<ThrowableOrdnanceItem> M84_FLASHBANG = throwable(OrdnanceSpec.M84_FLASHBANG, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> ZARYA3_FLASHBANG = throwable(OrdnanceSpec.ZARYA3_FLASHBANG, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> NINE_BANG = throwable(OrdnanceSpec.NINE_BANG, 2);
    public static final DeferredItem<ThrowableOrdnanceItem> STINGER_GRENADE = throwable(OrdnanceSpec.STINGER, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> CS_GAS_GRENADE = throwable(OrdnanceSpec.CS_GAS, 2);

    public static final DeferredItem<ThrowableOrdnanceItem> M18_SMOKE = throwable(OrdnanceSpec.M18_SMOKE, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> M18_SMOKE_GREEN = throwable(OrdnanceSpec.M18_SMOKE_GREEN, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> M18_SMOKE_RED = throwable(OrdnanceSpec.M18_SMOKE_RED, 4);
    public static final DeferredItem<ThrowableOrdnanceItem> RDG2B_SMOKE = throwable(OrdnanceSpec.RDG2B_SMOKE, 4);

    public static final DeferredItem<GlowStickItem> CHEMLIGHT_GREEN = glowItem(CHEMLIGHT_GREEN_BLOCK, 16);
    public static final DeferredItem<GlowStickItem> CHEMLIGHT_RED = glowItem(CHEMLIGHT_RED_BLOCK, 16);
    public static final DeferredItem<GlowStickItem> CHEMLIGHT_BLUE = glowItem(CHEMLIGHT_BLUE_BLOCK, 16);
    public static final DeferredItem<GlowStickItem> CHEMLIGHT_IR = glowItem(CHEMLIGHT_IR_BLOCK, 16);
    public static final DeferredItem<GlowStickItem> ROAD_FLARE = glowItem(ROAD_FLARE_BLOCK, 8);

    public static final DeferredItem<ThrowableOrdnanceItem> DECOY_GRENADE = throwable(OrdnanceSpec.DECOY, 4);
    public static final DeferredItem<RangefinderItem> RANGEFINDER = ITEMS.registerItem("rangefinder",
            RangefinderItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<OptiwandItem> OPTIWAND = ITEMS.registerItem("optiwand",
            OptiwandItem::new, new Item.Properties().stacksTo(1));

    // --- Batch 3 Items: Shields, Traps, WP & Handheld Recon -----------------------------------------------------------------

    public static final DeferredItem<TacticalShieldItem> RIOT_SHIELD = ITEMS.registerItem("riot_shield",
            p -> new TacticalShieldItem(TacticalShieldItem.Kind.RIOT, p));
    public static final DeferredItem<TacticalShieldItem> BALLISTIC_SHIELD = ITEMS.registerItem("ballistic_shield",
            p -> new TacticalShieldItem(TacticalShieldItem.Kind.BALLISTIC, p));
    public static final DeferredItem<TacticalShieldItem> BRIEFCASE_SHIELD = ITEMS.registerItem("briefcase_shield",
            p -> new TacticalShieldItem(TacticalShieldItem.Kind.BRIEFCASE, p));
    public static final DeferredItem<DeployableShieldItem> DEPLOYABLE_SHIELD = ITEMS.registerItem("deployable_shield",
            p -> new DeployableShieldItem(DEPLOYABLE_SHIELD_BLOCK.get(), p));

    public static final DeferredItem<OrdnanceBlockItem> PRESSURE_MINE = ITEMS.registerItem("pressure_mine",
            p -> new OrdnanceBlockItem(PRESSURE_MINE_BLOCK.get(), p.stacksTo(4), true));
    public static final DeferredItem<OrdnanceBlockItem> BOUNCING_BETTY = ITEMS.registerItem("bouncing_betty",
            p -> new OrdnanceBlockItem(BOUNCING_BETTY_BLOCK.get(), p.stacksTo(2), true));
    public static final DeferredItem<OrdnanceBlockItem> DOOR_BOOBY_TRAP = ITEMS.registerItem("door_booby_trap",
            p -> new OrdnanceBlockItem(DOOR_BOOBY_TRAP_BLOCK.get(), p.stacksTo(4), true));
    public static final DeferredItem<OrdnanceBlockItem> SLAM_MINE = ITEMS.registerItem("slam_mine",
            p -> new OrdnanceBlockItem(SLAM_MINE_BLOCK.get(), p.stacksTo(2), true));
    public static final DeferredItem<OrdnanceBlockItem> IED_CHARGE = ITEMS.registerItem("ied_charge",
            p -> new OrdnanceBlockItem(IED_CHARGE_BLOCK.get(), p.stacksTo(1), true));
    public static final DeferredItem<CellphoneDetonatorItem> CELLPHONE_DETONATOR = ITEMS.registerItem("cellphone_detonator",
            CellphoneDetonatorItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<OrdnanceBlockItem> CONCERTINA_WIRE = ITEMS.registerItem("concertina_wire",
            p -> new OrdnanceBlockItem(CONCERTINA_WIRE_BLOCK.get(), p.stacksTo(8), true));
    public static final DeferredItem<OrdnanceBlockItem> BEAR_TRAP = ITEMS.registerItem("bear_trap",
            p -> new OrdnanceBlockItem(BEAR_TRAP_BLOCK.get(), p.stacksTo(4), true));
    public static final DeferredItem<OrdnanceBlockItem> LASER_TRIP_ALARM = ITEMS.registerItem("laser_trip_alarm",
            p -> new OrdnanceBlockItem(LASER_TRIP_ALARM_BLOCK.get(), p.stacksTo(4), true));
    public static final DeferredItem<ThrowableOrdnanceItem> M15_WP_GRENADE = throwable(OrdnanceSpec.M15_WP, 2);

    public static final DeferredItem<ThermalMonocularItem> THERMAL_MONOCULAR = ITEMS.registerItem("thermal_monocular",
            ThermalMonocularItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<TacticalBinocularsItem> TACTICAL_BINOCULARS = ITEMS.registerItem("tactical_binoculars",
            TacticalBinocularsItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<ShotDetectorItem> SHOT_DETECTOR = ITEMS.registerItem("shot_detector",
            ShotDetectorItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<OrdnanceBlockItem> MOTION_SENSOR_BEACON = ITEMS.registerItem("motion_sensor_beacon",
            p -> new OrdnanceBlockItem(MOTION_SENSOR_BEACON_BLOCK.get(), p.stacksTo(2), true));

    public static final List<DeferredItem<? extends Item>> BATCH2_ITEMS = List.of(
            M84_FLASHBANG, ZARYA3_FLASHBANG, NINE_BANG, STINGER_GRENADE, CS_GAS_GRENADE,
            M18_SMOKE, M18_SMOKE_GREEN, M18_SMOKE_RED, RDG2B_SMOKE,
            CHEMLIGHT_GREEN, CHEMLIGHT_RED, CHEMLIGHT_BLUE, CHEMLIGHT_IR, ROAD_FLARE,
            DECOY_GRENADE, RANGEFINDER, OPTIWAND);

    public static final List<DeferredItem<? extends Item>> BATCH3_ITEMS = List.of(
            RIOT_SHIELD, BALLISTIC_SHIELD, BRIEFCASE_SHIELD, DEPLOYABLE_SHIELD,
            PRESSURE_MINE, BOUNCING_BETTY, DOOR_BOOBY_TRAP, SLAM_MINE,
            IED_CHARGE, CELLPHONE_DETONATOR, CONCERTINA_WIRE, BEAR_TRAP,
            LASER_TRIP_ALARM, M15_WP_GRENADE,
            THERMAL_MONOCULAR, TACTICAL_BINOCULARS, SHOT_DETECTOR, MOTION_SENSOR_BEACON);

    public static final List<DeferredItem<? extends Item>> ORDNANCE_ITEMS = List.of(
            M67_GRENADE, F1_GRENADE, RGD5_GRENADE, RGN_GRENADE, VOG25_GRENADE,
            MOLOTOV, AN_M14_THERMITE, M15_WP_GRENADE,
            C2_CHARGE, C4_CHARGE, M57_DETONATOR, CLAYMORE, TRIPWIRE_TRAP,
            M84_FLASHBANG, ZARYA3_FLASHBANG, NINE_BANG, STINGER_GRENADE, CS_GAS_GRENADE,
            M18_SMOKE, M18_SMOKE_GREEN, M18_SMOKE_RED, RDG2B_SMOKE,
            CHEMLIGHT_GREEN, CHEMLIGHT_RED, CHEMLIGHT_BLUE, CHEMLIGHT_IR, ROAD_FLARE,
            DECOY_GRENADE, RANGEFINDER, OPTIWAND,
            RIOT_SHIELD, BALLISTIC_SHIELD, BRIEFCASE_SHIELD, DEPLOYABLE_SHIELD,
            PRESSURE_MINE, BOUNCING_BETTY, DOOR_BOOBY_TRAP, SLAM_MINE,
            IED_CHARGE, CELLPHONE_DETONATOR, CONCERTINA_WIRE, BEAR_TRAP,
            LASER_TRIP_ALARM,
            THERMAL_MONOCULAR, TACTICAL_BINOCULARS, SHOT_DETECTOR, MOTION_SENSOR_BEACON);

    static {
        TABS.register("ordnance", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.apoc_gear.ordnance"))
                .icon(() -> M67_GRENADE.toStack())
                .displayItems((params, out) -> ORDNANCE_ITEMS.forEach(out::accept))
                .build());
    }

    private Ordnance() {}

    public static void register(IEventBus modBus) {
        ActiveCharges.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
        modBus.addListener(Ordnance::commonSetup);
        OrdnancePackets.register(modBus);
        NeoForge.EVENT_BUS.addListener(Ordnance::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(TacticalShieldItem::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(DeployableShieldBlock::onAreaStrike);
        NeoForge.EVENT_BUS.addListener(ReconSensors::onNoise);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            for (DeferredItem<? extends Item> holder : ORDNANCE_ITEMS) {
                if (holder.get() instanceof ThrowableOrdnanceItem || holder.get() instanceof GlowStickItem) {
                    DispenserBlock.registerProjectileBehavior(holder.get());
                }
            }
        });
    }

    /** Prevent doors/trapdoors from toggling when sticking C2 charges or snaking an Optiwand probe under a door. */
    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Block clicked = event.getLevel().getBlockState(event.getPos()).getBlock();
        if (event.getItemStack().is(C2_CHARGE.get()) || event.getItemStack().is(DOOR_BOOBY_TRAP.get())) {
            if (clicked instanceof DoorBlock || clicked instanceof TrapDoorBlock) {
                event.setUseBlock(TriState.FALSE);
            }
        } else if (event.getItemStack().is(OPTIWAND.get())) {
            if (clicked instanceof DoorBlock) {
                event.setUseBlock(TriState.FALSE);
            }
        }
    }

    private static DeferredBlock<GlowStickBlock> glowBlock(GlowStickBlock.GlowKind kind) {
        return BLOCKS.registerBlock(kind.id,
                p -> new GlowStickBlock(kind, p),
                BlockBehaviour.Properties.of()
                        .instabreak()
                        .noOcclusion()
                        .noCollission()
                        .sound(SoundType.WOOD)
                        .lightLevel(s -> kind == GlowStickBlock.GlowKind.IR ? 0 : (s.getValue(GlowStickBlock.LIT) ? kind.lightLevel : 0)));
    }

    private static DeferredItem<GlowStickItem> glowItem(DeferredBlock<GlowStickBlock> block, int stackSize) {
        return ITEMS.registerItem(block.getId().getPath(),
                p -> new GlowStickItem(block.get(), p),
                new Item.Properties().stacksTo(stackSize));
    }

    private static DeferredItem<ThrowableOrdnanceItem> throwable(OrdnanceSpec spec, int stackSize) {
        return ITEMS.registerItem(spec.id,
                p -> new ThrowableOrdnanceItem(spec, p),
                new Item.Properties().stacksTo(stackSize));
    }
}
