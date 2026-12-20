package dev.apoc.facility.military;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Overhead steel assist monorail ({@code apoc_facility:ceiling_rail}) hung along bunker ceilings so the heavy-armored
 * Juggernaut boss can traverse corridors and halls. Zero collision so players and mobs walk freely underneath and
 * projectiles pass cleanly through; explosions deform hit segments into {@code broken=true} instead of creating craters.
 */
public class CeilingRailBlock extends Block {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty BROKEN = BooleanProperty.create("broken");
    public static final EnumProperty<Mount> MOUNT = EnumProperty.create("mount", Mount.class);

    public enum Mount implements StringRepresentable {
        /** Flush I-beam against the ceiling top face (Y = 13..16px; standard 3-block-tall corridors). */
        FLUSH("flush"),
        /** Mounted at the top of a 4-block-tall hall (floor + 3): adds short vertical drop-hanger rods down to Y = 0..3px. */
        DROP("drop"),
        /** Mounted at floor + 2 across a 4-block-tall hall: keeps I-beam at Y = 13..16px with upward hanger struts to the ceiling above. */
        SUSPENDED("suspended");

        private final String serialized;

        Mount(String serialized) {
            this.serialized = serialized;
        }

        @Override
        public String getSerializedName() {
            return serialized;
        }
    }

    private static final VoxelShape[] FLUSH_SHAPES = buildShapes(false);
    private static final VoxelShape[] DROP_SHAPES = buildShapes(true);

    public CeilingRailBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(NORTH, false)
                .setValue(EAST, false)
                .setValue(SOUTH, false)
                .setValue(WEST, false)
                .setValue(POWERED, false)
                .setValue(BROKEN, false)
                .setValue(MOUNT, Mount.FLUSH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, POWERED, BROKEN, MOUNT);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = (state.getValue(NORTH) ? 1 : 0)
                | (state.getValue(EAST) ? 2 : 0)
                | (state.getValue(SOUTH) ? 4 : 0)
                | (state.getValue(WEST) ? 8 : 0);
        return state.getValue(MOUNT) == Mount.DROP ? DROP_SHAPES[mask] : FLUSH_SHAPES[mask];
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        return withConnections(level, pos, defaultBlockState());
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighborState,
            LevelAccessor level, BlockPos currentPos, BlockPos neighborPos) {
        BlockState updated = withConnections(level, currentPos, state);
        if (updated.getValue(BROKEN) && updated.getValue(POWERED)) {
            updated = updated.setValue(POWERED, false);
        }
        // A block put in or taken out of a doorway step parts or joins the track without a rail coming or going:
        // which side still reaches a motor is looked at again on the next tick.
        if (level instanceof ServerLevel && linksChanged(state, updated)) {
            level.scheduleTick(currentPos, this, 1);
        }
        return updated;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        CeilingRailNetwork.refreshAround(level, pos);
    }

    private static boolean linksChanged(BlockState a, BlockState b) {
        return a.getValue(NORTH) != b.getValue(NORTH) || a.getValue(EAST) != b.getValue(EAST)
                || a.getValue(SOUTH) != b.getValue(SOUTH) || a.getValue(WEST) != b.getValue(WEST);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide && level instanceof ServerLevel sl && !oldState.is(this)) {
            BlockState synced = withConnections(sl, pos, state);
            if (synced != state) {
                sl.setBlock(pos, synced, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            syncNeighborConnections(sl, pos);
            CeilingRailNetwork.refreshAround(sl, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!level.isClientSide && level instanceof ServerLevel sl && !state.is(newState.getBlock())) {
            syncNeighborConnections(sl, pos);
            CeilingRailNetwork.refreshAround(sl, pos);
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_180 -> state
                    .setValue(NORTH, state.getValue(SOUTH))
                    .setValue(EAST, state.getValue(WEST))
                    .setValue(SOUTH, state.getValue(NORTH))
                    .setValue(WEST, state.getValue(EAST));
            case COUNTERCLOCKWISE_90 -> state
                    .setValue(NORTH, state.getValue(EAST))
                    .setValue(EAST, state.getValue(SOUTH))
                    .setValue(SOUTH, state.getValue(WEST))
                    .setValue(WEST, state.getValue(NORTH));
            case CLOCKWISE_90 -> state
                    .setValue(NORTH, state.getValue(WEST))
                    .setValue(EAST, state.getValue(NORTH))
                    .setValue(SOUTH, state.getValue(EAST))
                    .setValue(WEST, state.getValue(SOUTH));
            default -> state;
        };
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return switch (mirror) {
            case LEFT_RIGHT -> state
                    .setValue(NORTH, state.getValue(SOUTH))
                    .setValue(SOUTH, state.getValue(NORTH));
            case FRONT_BACK -> state
                    .setValue(EAST, state.getValue(WEST))
                    .setValue(WEST, state.getValue(EAST));
            default -> super.mirror(state, mirror);
        };
    }

    /** True if {@code state} is a ceiling rail or drive motor that can join the track graph. */
    public static boolean isRailOrMotor(BlockState state) {
        return state.is(MilitaryBlocks.CEILING_RAIL.get()) || state.is(MilitaryBlocks.RAIL_MOTOR.get());
    }

    /**
     * Finds the connected rail or motor node in cardinal direction {@code dir}, supporting both level horizontal links
     * ({@code dy = 0}) and symmetric 1-block doorway transitions ({@code dy = ±1}) between 3-tall corridors and 4-tall halls.
     */
    public static @Nullable BlockPos findNeighborNode(BlockGetter level, BlockPos pos, Direction dir) {
        BlockPos same = pos.relative(dir);
        if (isRailOrMotor(level.getBlockState(same))) {
            return same;
        }
        BlockPos up = same.above();
        if (!isRailOrMotor(level.getBlockState(pos.above()))
                && level.getBlockState(same).getCollisionShape(level, same).isEmpty()
                && isRailOrMotor(level.getBlockState(up))) {
            return up;
        }
        BlockPos down = same.below();
        if (!isRailOrMotor(level.getBlockState(pos.below()))
                && !isRailOrMotor(level.getBlockState(same))
                && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()
                && isRailOrMotor(level.getBlockState(down))) {
            return down;
        }
        return null;
    }

    /** Returns all connected rail/motor neighbor positions around {@code pos} across {@code dy ∈ {-1, 0, +1}}. */
    public static List<BlockPos> connectedNeighborPositions(BlockGetter level, BlockPos pos) {
        List<BlockPos> neighbors = new ArrayList<>(4);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos next = findNeighborNode(level, pos, dir);
            if (next != null) {
                neighbors.add(next);
            }
        }
        return neighbors;
    }

    /** Computes the appropriate mount geometry (flush, 4-tall drop hanger, or suspended upward hanger). */
    public static Mount computeMount(LevelReader level, BlockPos pos) {
        BlockPos abovePos = pos.above();
        BlockState above = level.getBlockState(abovePos);
        if (!above.isFaceSturdy(level, abovePos, Direction.DOWN)) {
            BlockPos above2 = pos.above(2);
            if (level.getBlockState(above2).isFaceSturdy(level, above2, Direction.DOWN)) {
                return Mount.SUSPENDED;
            }
            return Mount.FLUSH;
        }
        if (level.getBlockState(pos.below(1)).getCollisionShape(level, pos.below(1)).isEmpty()
                && level.getBlockState(pos.below(2)).getCollisionShape(level, pos.below(2)).isEmpty()
                && level.getBlockState(pos.below(3)).getCollisionShape(level, pos.below(3)).isEmpty()
                && level.getBlockState(pos.below(4)).isFaceSturdy(level, pos.below(4), Direction.UP)) {
            return Mount.DROP;
        }
        return Mount.FLUSH;
    }

    /** Recomputes N/E/S/W connection flags and mount mode for a rail at {@code pos}. */
    public static BlockState withConnections(LevelReader level, BlockPos pos, BlockState state) {
        return state
                .setValue(NORTH, findNeighborNode(level, pos, Direction.NORTH) != null)
                .setValue(EAST, findNeighborNode(level, pos, Direction.EAST) != null)
                .setValue(SOUTH, findNeighborNode(level, pos, Direction.SOUTH) != null)
                .setValue(WEST, findNeighborNode(level, pos, Direction.WEST) != null)
                .setValue(MOUNT, computeMount(level, pos));
    }

    /** Updates N/E/S/W & mount flags on adjacent (including {@code dy = ±1} doorway-stepped) ceiling rails. */
    public static void syncNeighborConnections(ServerLevel level, BlockPos center) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos np = center.relative(dir).above(dy);
                BlockState ns = level.getBlockState(np);
                if (!ns.is(MilitaryBlocks.CEILING_RAIL.get())) continue;
                BlockState updated = withConnections(level, np, ns);
                if (updated != ns) {
                    level.setBlock(np, updated, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    private static VoxelShape[] buildShapes(boolean drop) {
        VoxelShape[] shapes = new VoxelShape[16];
        VoxelShape center = drop
                ? Shapes.or(Block.box(5, 0, 5, 11, 16, 11), Block.box(4, 14, 4, 12, 16, 12))
                : Block.box(5, 13, 5, 11, 16, 11);
        double yMin = drop ? 0.0 : 13.0;
        double yMax = drop ? 4.0 : 16.0;
        VoxelShape north = Block.box(5, yMin, 0, 11, yMax, 5);
        VoxelShape east = Block.box(11, yMin, 5, 16, yMax, 11);
        VoxelShape south = Block.box(5, yMin, 11, 11, yMax, 16);
        VoxelShape west = Block.box(0, yMin, 5, 5, yMax, 11);
        for (int mask = 0; mask < 16; mask++) {
            VoxelShape s = center;
            if ((mask & 1) != 0) s = Shapes.or(s, north);
            if ((mask & 2) != 0) s = Shapes.or(s, east);
            if ((mask & 4) != 0) s = Shapes.or(s, south);
            if ((mask & 8) != 0) s = Shapes.or(s, west);
            shapes[mask] = s;
        }
        return shapes;
    }
}
