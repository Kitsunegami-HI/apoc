package dev.apoc.facility.military;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.VoxelShapes;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shared horizontal + waterlogged prop block parameterized by a {@link ShapePreset} so static military props and
 * decorative container shells do not duplicate facing, waterlogging, and hitbox boilerplate.
 */
public class HorizontalPropBlock extends Block implements SimpleWaterloggedBlock {
    public enum ShapePreset implements StringRepresentable {
        FULL("full", Block.box(0, 0, 0, 16, 16, 16)),
        GABION("gabion", Block.box(0, 0, 0, 16, 16, 16)),
        JERSEY_BARRIER("jersey_barrier", Block.box(0, 0, 3, 16, 14, 13)),
        CZECH_HEDGEHOG("czech_hedgehog", Block.box(1, 0, 1, 15, 14, 15)),
        WIRE_MESH_TOP("wire_mesh_top", Block.box(0, 0, 5, 16, 12, 12)),
        TRAFFIC_BARRIER("traffic_barrier", Block.box(0, 0, 4, 16, 14, 12)),
        BALLISTIC_SHIELD("ballistic_shield", Block.box(0, 0, 6, 16, 16, 10)),
        WARNING_POST("warning_post", Block.box(4, 0, 4, 12, 16, 12)),
        AMMO_CRATE("ammo_crate", Block.box(0, 0, 0, 16, 14, 16)),
        WEAPON_CASE("weapon_case", Block.box(0, 0, 3, 16, 8, 13)),
        TRANSIT_CASE("transit_case", Block.box(1, 0, 2, 15, 10, 14)),
        CANOPY_THIN("canopy_thin", Block.box(0, 12, 0, 16, 16, 16)),
        TENT_ROOF("tent_roof", Block.box(0, 8, 0, 16, 16, 16)),
        THIN_WALL("thin_wall", Block.box(0, 0, 6, 16, 16, 10)),
        WALL_PLATE("wall_plate", Block.box(0, 0, 13, 16, 16, 16)),
        ANTENNA("antenna", Block.box(5, 0, 5, 11, 16, 11)),
        /** The lowest of a light mast's poles: on a footing, a cabinet on its front. */
        MAST_FOOT("mast_foot", Shapes.or(ANTENNA.byFacing.get(Direction.NORTH), Block.box(1.5, 0, 1.5, 14.5, 4, 14.5), Block.box(4.4, 4, 0.8, 11.6, 12.5, 4))),
        TABLE("table", Block.box(0, 0, 0, 16, 14, 16)),
        WALL_BOARD("wall_board", Block.box(0, 1, 14, 16, 15, 16)),
        LOW_FRAME("low_frame", Block.box(0, 0, 0, 16, 10, 16)),
        CHAIR("chair", Block.box(3, 0, 3, 13, 14, 13)),
        LOCKER("locker", Block.box(1, 0, 1, 15, 16, 16)),
        BARREL("barrel", Block.box(2, 0, 2, 14, 16, 14)),
        PALLET("pallet", Block.box(0, 0, 0, 16, 4, 16)),
        EXTINGUISHER("extinguisher", Block.box(5, 0, 5, 11, 13, 11)),
        STRETCHER("stretcher", Block.box(1, 0, 0, 15, 5, 16)),
        FALLEN_DOOR("fallen_door", Block.box(0, 0, 0, 16, 2, 16)),
        FLOODLIGHT("floodlight", Block.box(2, 0, 2, 14, 16, 14)),
        CEILING_LAMP("ceiling_lamp", Block.box(1, 11, 5, 15, 16, 11)),
        BEACON("beacon", Block.box(5, 5, 11, 11, 11, 16)),
        WALL_SIGN("wall_sign", Block.box(2, 5, 14, 14, 12, 16)),
        CAMERA("camera", Block.box(5, 6, 8, 11, 12, 16)),
        SENSOR("sensor", Block.box(5, 5, 12, 11, 11, 16)),
        BREAKER("breaker", Block.box(2, 1, 12, 14, 15, 16)),
        SPEAKER("speaker", Block.box(4, 4, 9, 12, 12, 16)),
        GENERATOR("generator", Block.box(1, 0, 2, 15, 13, 14)),
        CONSOLE("console", Block.box(1, 0, 2, 15, 12, 14)),
        TERMINAL("terminal", Block.box(1, 0, 2, 15, 13, 14)),
        CONDUIT("conduit", Block.box(4, 0, 4, 12, 16, 12)),
        /** Two blocks tall, in one: the suit on it is a person's size. */
        HAZMAT_RACK("hazmat_rack", Block.box(1, 0, 10, 15, 31, 16)),
        IV_STAND("iv_stand", Block.box(5, 0, 5, 11, 16, 11)),
        RATION_BOX("ration_box", Block.box(3, 0, 4, 13, 7, 12)),
        JERRYCAN("jerrycan", Block.box(5, 0, 4, 11, 10, 12)),
        SLEEPING_BAG("sleeping_bag", Block.box(2, 0, 0, 14, 3, 16)),
        FIRST_AID_KIT("first_aid_kit", Block.box(3, 0, 5, 13, 5, 11)),
        FOOTLOCKER("footlocker", Block.box(1, 0, 3, 15, 8, 13)),
        CATWALK("catwalk", Block.box(0, 14, 0, 16, 16, 16)),
        CATWALK_RAILING("catwalk_railing", Block.box(0, 0, 14, 16, 16, 16)),
        HEAVY_MG("heavy_mg", Block.box(1, 0, 0, 15, 16, 16)),
        MORTAR("mortar", Block.box(2, 0, 2, 14, 14, 14)),
        AUTO_TURRET("auto_turret", Block.box(2, 0, 2, 14, 16, 14)),
        SEARCHLIGHT("searchlight", Block.box(2, 0, 2, 14, 16, 14)),
        ORDNANCE_RACK("ordnance_rack", Block.box(0, 0, 9, 16, 16, 16)),
        ARMOR_STAND("armor_stand", Block.box(2, 0, 3, 14, 16, 13)),
        HOSPITAL_BED("hospital_bed", Block.box(0, 0, 1, 16, 12, 15)),
        OPERATING_TABLE("operating_table", Block.box(1, 0, 1, 15, 13, 15)),
        SURGICAL_LAMP("surgical_lamp", Block.box(2, 10, 2, 14, 16, 14)),
        VITAL_MONITOR("vital_monitor", Block.box(2, 0, 4, 14, 11, 13)),
        AUTOCLAVE("autoclave", Block.box(2, 0, 2, 14, 13, 14)),
        MESS_BENCH("mess_bench", Block.box(0, 0, 4, 16, 8, 12)),
        WATER_DISPENSER("water_dispenser", Block.box(3, 0, 3, 13, 16, 13)),
        FIELD_STOVE("field_stove", Block.box(1, 0, 1, 15, 14, 15)),
        WASHBASIN("washbasin", Block.box(0, 0, 2, 16, 16, 16)),
        TOILET("toilet", Block.box(3, 0, 2, 13, 15, 16)),
        WARDROBE("wardrobe", Block.box(0, 0, 1, 16, 16, 16)),
        WALL_PIPES("wall_pipes", Block.box(0, 1, 13.5, 16, 15, 16)),
        CABLE_TRAY("cable_tray", Block.box(0, 11, 9, 16, 16, 16)),
        GURNEY("gurney", Block.box(1, 0, 0, 15, 13, 16)),
        A_FRAME("a_frame", Block.box(2, 0, 3, 14, 14, 13)),
        CEILING_PANEL("ceiling_panel", Block.box(1, 14, 1, 15, 16, 15)),
        DECON_ARCH("decon_arch", Shapes.or(Block.box(0, 0, 4, 2, 16, 12), Block.box(14, 0, 4, 16, 16, 12), Block.box(0, 14, 4, 16, 16, 12)));

        public static final Codec<ShapePreset> CODEC = StringRepresentable.fromEnum(ShapePreset::values);
        private final String name;
        private final Map<Direction, VoxelShape> byFacing = new EnumMap<>(Direction.class);

        ShapePreset(String name, VoxelShape northShape) {
            this.name = name;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                byFacing.put(dir, VoxelShapes.rotateHorizontal(northShape, dir));
            }
        }

        public VoxelShape shape(Direction facing) {
            return byFacing.getOrDefault(facing, byFacing.get(Direction.NORTH));
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final MapCodec<HorizontalPropBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ShapePreset.CODEC.fieldOf("preset").forGetter(b -> b.preset),
            Codec.BOOL.optionalFieldOf("wall_placed", false).forGetter(b -> b.wallPlaced),
            propertiesCodec()
    ).apply(i, HorizontalPropBlock::new));

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private final ShapePreset preset;
    private final boolean wallPlaced;

    public HorizontalPropBlock(ShapePreset preset, Properties properties) {
        this(preset, false, properties);
    }

    public HorizontalPropBlock(ShapePreset preset, boolean wallPlaced, Properties properties) {
        super(properties);
        this.preset = preset;
        this.wallPlaced = wallPlaced;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    public ShapePreset preset() {
        return preset;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return preset.shape(state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        Direction facing = wallPlaced && context.getClickedFace().getAxis().isHorizontal()
                ? context.getClickedFace()
                : context.getHorizontalDirection().getOpposite();
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** Vanilla would have mobs walk into anything that is not a full cube. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }
}
