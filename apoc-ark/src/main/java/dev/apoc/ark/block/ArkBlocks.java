package dev.apoc.ark.block;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.cabin.WorkshopUnit;
import dev.apoc.ark.cabin.WorkshopDrive;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** apoc-ark's blocks; their items are in {@code ArkItems}. */
public final class ArkBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocArk.MODID);

    /**
     * Two blocks tall. It fills neither block, so it hides none of the faces next to it ({@code noOcclusion}) and stops
     * no light; pistons cannot move it.
     */
    public static final DeferredBlock<LandingPodBlock> LANDING_POD = BLOCKS.register("landing_pod",
            () -> new LandingPodBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 6f).sound(SoundType.METAL)
                    .noOcclusion().pushReaction(PushReaction.BLOCK)));
    /** The drop hatch a landing pod stands on in the pod bay: only for looks, a plain full block. */
    public static final DeferredBlock<Block> LANDING_POD_BASE = BLOCKS.registerSimpleBlock("landing_pod_base",
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 6f).sound(SoundType.METAL));
    /**
     * The warehouse cabinet, the delivery machine, the ferry desk, the chart table and the repair station. Fixtures of the hull, camps and safehouses: in
     * survival nobody breaks one or takes one along. None of their models fills the block, so they hide none of the faces
     * next to them ({@code noOcclusion}).
     */
    public static final DeferredBlock<FacingBlock.WarehouseCabinet> WAREHOUSE_CABINET = BLOCKS.register("warehouse_cabinet",
            () -> new FacingBlock.WarehouseCabinet(fixture()));
    public static final DeferredBlock<FacingBlock.DeliveryMachine> DELIVERY_MACHINE = BLOCKS.register("delivery_machine",
            () -> new FacingBlock.DeliveryMachine(fixture()));
    public static final DeferredBlock<FacingBlock.FerryDesk> FERRY_DESK = BLOCKS.register("ferry_desk",
            () -> new FacingBlock.FerryDesk(fixture()));
    public static final DeferredBlock<BridgeStation.Table> CHART_TABLE = BLOCKS.register("chart_table",
            () -> new BridgeStation.Table(fixture().lightLevel(s -> s.getValue(BridgeStation.Table.WIDE) ? 12 : 0)));
    public static final DeferredBlock<BridgeStation.Wing> BRIDGE_WING = BLOCKS.register("bridge_wing",
            () -> new BridgeStation.Wing(fixture().lightLevel(s -> 6)));
    public static final DeferredBlock<BridgeStation.Console> BRIDGE_CONSOLE = BLOCKS.register("bridge_console",
            () -> new BridgeStation.Console(fixture().lightLevel(s -> 10)));
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocArk.MODID);
    public static final Supplier<BlockEntityType<BridgeStation.Projector>> PROJECTOR = ENTITIES.register("chart_projector",
            () -> BlockEntityType.Builder.of(BridgeStation.Projector::new, CHART_TABLE.get(), BRIDGE_CONSOLE.get()).build(null));
    /** The cabin lift: on the hull it takes players up to the cabins; in the foyer, back down. */
    public static final DeferredBlock<CabinLiftBlock> CABIN_LIFT = BLOCKS.register("cabin_lift",
            () -> new CabinLiftBlock(fixture().forceSolidOn().lightLevel(s -> 13).isValidSpawn((s, l, p, type) -> false)));
    public static final DeferredBlock<LiftFrame> LIFT_FRAME = BLOCKS.register("lift_frame",
            () -> new LiftFrame(fixture().forceSolidOn().lightLevel(s -> s.getValue(LiftFrame.CELL) == 31 ? 14 : 0)));
    public static final DeferredBlock<RecoveryPod> RECOVERY_POD = BLOCKS.register("recovery_pod",
            () -> new RecoveryPod(fixture().forceSolidOn().lightLevel(s -> 6)));
    public static final DeferredBlock<WorkshopUnit> WORKSHOP = BLOCKS.register("workshop_unit",
            () -> new WorkshopUnit(fixture().forceSolidOn().lightLevel(WorkshopUnit::light)));
    public static final DeferredBlock<WorkshopDrive> WORKSHOP_DRIVE = BLOCKS.register("workshop_drive",
            () -> new WorkshopDrive(fixture().forceSolidOn()));
    public static final Supplier<BlockEntityType<WorkshopDrive.Motor>> WORKSHOP_MOTOR = ENTITIES.register("workshop_drive",
            () -> BlockEntityType.Builder.of(WorkshopDrive.Motor::new, WORKSHOP_DRIVE.get()).build(null));
    public static final DeferredBlock<Aquarium> AQUARIUM = BLOCKS.register("bath_aquarium",
            () -> new Aquarium(fixture().lightLevel(s -> 12)));
    public static final Supplier<BlockEntityType<Aquarium.Display>> AQUARIUM_DISPLAY = ENTITIES.register("bath_aquarium",
            () -> BlockEntityType.Builder.of(Aquarium.Display::new, AQUARIUM.get()).build(null));
    public static final DeferredBlock<BathFitting> BATH = BLOCKS.register("bath_fitting",
            () -> new BathFitting(fixture().forceSolidOn().lightLevel(BathFitting::light).isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false).isValidSpawn((s, l, p, type) -> false)));
    public static final DeferredBlock<SuiteDetail> SUITE_DETAIL = BLOCKS.register("suite_detail",
            () -> new SuiteDetail(fixture().forceSolidOn().lightLevel(SuiteDetail::light)));
    /** The repair station, on the bridge: the ark's modules, and repairing them. */
    public static final DeferredBlock<FacingBlock.RepairStation> REPAIR_STATION = BLOCKS.register("repair_station",
            () -> new FacingBlock.RepairStation(fixture()));
    /**
     * A cabin's own walls and floor, and its ceiling, a skylight: nobody breaks them, pistons do not move them,
     * explosions and withers leave them, nothing grows or spawns on them. They have no item: the room puts them there.
     */
    public static final DeferredBlock<CabinWallBlock> CABIN_WALL = BLOCKS.register("cabin_wall",
            () -> new CabinWallBlock(boundary().sound(SoundType.METAL)
                    .lightLevel(s -> s.getValue(CabinWallBlock.FINISH) == CabinWallBlock.Finish.PENDANT ? 15 : 0)));
    public static final DeferredBlock<CabinSkylightBlock> CABIN_SKYLIGHT = BLOCKS.register("cabin_skylight",
            () -> new CabinSkylightBlock(boundary().sound(SoundType.GLASS).noOcclusion()
                    .lightLevel(s -> s.getValue(CabinSkylightBlock.FRAME).lamp() ? 12 : 0).isRedstoneConductor((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));

    private ArkBlocks() {}

    private static BlockBehaviour.Properties boundary() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).pushReaction(PushReaction.BLOCK).noLootTable()
                .isValidSpawn((s, l, p, type) -> false);
    }

    private static BlockBehaviour.Properties fixture() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).sound(SoundType.METAL)
                .pushReaction(PushReaction.BLOCK).noLootTable().noOcclusion();
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ENTITIES.register(modBus);
    }
}
