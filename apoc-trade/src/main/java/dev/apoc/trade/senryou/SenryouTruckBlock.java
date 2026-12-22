package dev.apoc.trade.senryou;

import com.mojang.serialization.MapCodec;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The shopkeeper's loud yellow kei truck, its cargo box opened on the left side as a street stall: one block, three cells
 * wide, five high and seven long, each cell a block of its own that shows its piece of the model (drawn by
 * {@code tools/art/apoc_art/senryou.py}) and has its piece of the body to bump into. Taking out any cell takes the whole
 * truck; the stall's fixtures, blocks of their own, stay.
 *
 * <p>Cells: x across to the truck's right, y up, z back from the nose; {@code part} is x + 3 * (y + 5 * z). The nose faces
 * {@link #FACING}, so facing north the truck runs south from its nose and east from its left side, which is the shop
 * side. Not every cell is the truck's: the fixtures stand in some (the maneki-neko, the noren, the lanterns), and the
 * aisle behind the counter, where the shopkeeper stands, is open. A structure with the truck in it may be turned, not
 * mirrored: a mirrored truck would need mirrored models.
 *
 * <p>The box has two doors at the back, between fixed panels and under a header ({@link #OPEN}, the same in every cell).
 * Using the back of the truck, from outside or in, swings them open (out to stand square to the back) or shut, as a
 * wooden door sounds; open, the doorway is clear and a step under it leads up onto the box's floor, to the aisle and the
 * shelves. Mobs' ways lead through it too, and through nothing else of the truck; one in the box with the doors shut on it
 * gets them opened by {@link #letOut}. The doors open and shut; nothing about them lets the truck come apart.
 */
public final class SenryouTruckBlock extends Block {
    public static final MapCodec<SenryouTruckBlock> CODEC = simpleCodec(SenryouTruckBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int WIDTH = 3, HEIGHT = 5, LENGTH = 7;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, WIDTH * HEIGHT * LENGTH - 1);
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    /**
     * The body to bump into, in the truck's own pixels (x 0 .. 48 from its left, y up from the ground, z 0 .. 112 from
     * the nose), as the model has it but plainer. No box fills a cell whole, so no cell darkens its neighbours' corners.
     */
    private static final List<AABB> BODY = List.of(
            new AABB(1, 0, 3, 47, 12, 110),         // wheels, frame, the box's floor
            new AABB(3, 4, 0, 45, 27, 3),           // bumper and bull bar
            new AABB(2, 8, 3, 46, 46, 30),          // the cab
            new AABB(4, 46, 6, 44, 54, 30),         // its rack, lamps, the bag on it
            new AABB(0, 12, 30, 48, 64, 33),        // the box's front wall
            new AABB(0, 12, 108, 8, 64, 110),       // its back round the doors: the panels at its sides, the header
            new AABB(40, 12, 108, 48, 64, 110),
            new AABB(8, 60, 108, 40, 64, 110),
            new AABB(4, 5, 108, 44, 9, 112),        // the step under the doors
            new AABB(34, 12, 33, 48, 62, 108),      // the right wall and the shelves on it
            new AABB(0, 12, 33, 16, 24, 108),       // under the counter, the counter
            new AABB(0, 24, 33, 3, 62, 36),         // the opening's posts
            new AABB(0, 24, 105, 3, 62, 108),
            new AABB(0, 62, 31, 48, 64, 110),       // the roof
            new AABB(1, 64, 34, 47, 72, 108));      // the rack on it and its load
    /** The rear doors, shut. Open, they stand out behind the truck, out of its cells, and nobody bumps into them. */
    private static final AABB DOORS = new AABB(8, 12, 108, 40, 60, 110);
    private static final List<AABB> SHUT = Stream.concat(BODY.stream(), Stream.of(DOORS)).toList();
    /** The room in the box, from its front wall to its doors and from the counter to the shelves (from a little under its floor). */
    private static final AABB ROOM = new AABB(16, 8, 33, 34, 62, 110);
    /** Using the truck this near its back (in pixels from the nose), and under its roof, works its doors. */
    private static final double BACK = 107.5, ROOF = 64;

    private final Map<BlockState, VoxelShape> shapes = new IdentityHashMap<>();

    public SenryouTruckBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0).setValue(OPEN, false));
        for (BlockState state : stateDefinition.getPossibleStates()) shapes.put(state, shape(state));
    }

    @Override
    protected MapCodec<SenryouTruckBlock> codec() {
        return CODEC;
    }

    /** The cell's piece of the body, turned to its facing. */
    private static VoxelShape shape(BlockState state) {
        int part = state.getValue(PART);
        int x = part % WIDTH, y = part / WIDTH % HEIGHT, z = part / (WIDTH * HEIGHT);
        VoxelShape north = Shapes.empty();
        for (AABB box : state.getValue(OPEN) ? BODY : SHUT) {
            double x0 = Math.max(box.minX, 16 * x), x1 = Math.min(box.maxX, 16 * x + 16);
            double y0 = Math.max(box.minY, 16 * y), y1 = Math.min(box.maxY, 16 * y + 16);
            double z0 = Math.max(box.minZ, 16 * z), z1 = Math.min(box.maxZ, 16 * z + 16);
            if (x0 < x1 && y0 < y1 && z0 < z1) {
                north = Shapes.or(north, Block.box(x0 - 16 * x, y0 - 16 * y, z0 - 16 * z, x1 - 16 * x, y1 - 16 * y, z1 - 16 * z));
            }
        }
        return FixtureShapes.turned(north.optimize(), state.getValue(FACING));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state);
    }

    /** Using the back of the truck opens or shuts its doors; anywhere else it does nothing. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        Vec3 at = local(origin(pos, state), state.getValue(FACING), hit.getLocation());
        if (at.z < BACK || at.y >= ROOF) return InteractionResult.PASS;
        if (!level.isClientSide) setOpen(level, pos, state, !state.getValue(OPEN), player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Opens or shuts the doors of the truck the cell at {@code pos} ({@code state}) is part of: every cell of it takes the
     * state, and it sounds as a wooden door. False if they already were.
     */
    public static boolean setOpen(Level level, BlockPos pos, BlockState state, boolean open, @Nullable Entity who) {
        if (state.getValue(OPEN) == open) return false;
        Direction facing = state.getValue(FACING);
        BlockPos origin = origin(pos, state);
        for (int part = 0; part < WIDTH * HEIGHT * LENGTH; part++) {
            BlockPos at = cell(origin, facing, part);
            BlockState cell = level.getBlockState(at);
            if (cell.is(state.getBlock()) && cell.getValue(FACING) == facing && cell.getValue(PART) == part) {
                level.setBlock(at, cell.setValue(OPEN, open), Block.UPDATE_ALL);
            }
        }
        level.playSound(null, pos, open ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1f,
                level.getRandom().nextFloat() * 0.1f + 0.9f);
        level.gameEvent(who, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        return true;
    }

    /**
     * Opens the rear doors for {@code who}, standing in the box of a truck with them shut: the way out for one who cannot use
     * a block, as the shopkeeper once a player has taken her on (apoc-companion asks). False, and nothing done, if it stands
     * in no truck's box, or the doors are open.
     */
    public static boolean letOut(Level level, Entity who) {
        // Feet on the box's floor are three quarters of the way up the cell the floor is in.
        BlockPos pos = who.blockPosition();
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof SenryouTruckBlock && ROOM.contains(local(origin(pos, state), state.getValue(FACING), who.position()))
                && setOpen(level, pos, state, true, who);
    }

    /** The nose-left-bottom corner of the truck whose nose-left-bottom cell is at {@code origin}, in the world. */
    private static Vec3 corner(BlockPos origin, Direction facing) {
        Direction right = facing.getClockWise(), back = facing.getOpposite();
        return Vec3.atBottomCenterOf(origin).subtract(right.getStepX() * 0.5 + back.getStepX() * 0.5, 0,
                right.getStepZ() * 0.5 + back.getStepZ() * 0.5);
    }

    /** A point in the world in the truck's own pixels: x from its left, y up, z back from its nose. */
    public static Vec3 local(BlockPos origin, Direction facing, Vec3 point) {
        Vec3 d = point.subtract(corner(origin, facing));
        Direction right = facing.getClockWise(), back = facing.getOpposite();
        return new Vec3(16 * (d.x * right.getStepX() + d.z * right.getStepZ()), 16 * d.y, 16 * (d.x * back.getStepX() + d.z * back.getStepZ()));
    }

    /** A point in the truck's own pixels, in the world. */
    public static Vec3 world(BlockPos origin, Direction facing, double x, double y, double z) {
        Direction right = facing.getClockWise(), back = facing.getOpposite();
        return corner(origin, facing).add((x * right.getStepX() + z * back.getStepX()) / 16, y / 16,
                (x * right.getStepZ() + z * back.getStepZ()) / 16);
    }

    /** Where the cell {@code part} of a truck whose nose-left-bottom cell is at {@code origin} stands. */
    public static BlockPos cell(BlockPos origin, Direction facing, int part) {
        int x = part % WIDTH, y = part / WIDTH % HEIGHT, z = part / (WIDTH * HEIGHT);
        return origin.relative(facing.getClockWise(), x).above(y).relative(facing.getOpposite(), z);
    }

    /** The nose-left-bottom cell of the truck the cell at {@code pos} ({@code state}) is part of. */
    public static BlockPos origin(BlockPos pos, BlockState state) {
        int part = state.getValue(PART);
        int x = part % WIDTH, y = part / WIDTH % HEIGHT, z = part / (WIDTH * HEIGHT);
        Direction facing = state.getValue(FACING);
        return pos.relative(facing.getCounterClockWise(), x).below(y).relative(facing, z);
    }

    private boolean isCell(BlockState state, Direction facing, int part) {
        return state.is(this) && state.getValue(FACING) == facing && state.getValue(PART) == part;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            Direction facing = state.getValue(FACING);
            BlockPos origin = origin(pos, state);
            for (int part = 0; part < WIDTH * HEIGHT * LENGTH; part++) {
                BlockPos at = cell(origin, facing, part);
                if (!at.equals(pos) && isCell(level.getBlockState(at), facing, part)) {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /** A mirror turns the truck round as it does its nose and swaps its sides' cells, so the truck stays whole. */
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        int part = state.getValue(PART);
        int x = part % WIDTH, rest = part / WIDTH;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(PART, WIDTH - 1 - x + WIDTH * rest);
    }

    /**
     * The doorway is a way through with its doors open: the cells that nothing but the doors is in. No other cell is, though
     * nobody bumps into the goods on the counter: over it is no way for a mob.
     */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return type != PathComputationType.WATER && state.getValue(OPEN) && shapes.get(state).isEmpty()
                && !shapes.get(state.setValue(OPEN, false)).isEmpty();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, OPEN);
    }
}
