package dev.apoc.raid.loot;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A loot container two blocks wide and two deep, one high (#86: a cargo crate). Its four blocks are {@code part} 0-3:
 * part 0 is the main one, the front left seen from the front; 1 is to its right, 2 behind it, 3 behind 1. Right and
 * back go with {@code facing}, so a structure turned round keeps it whole; mirrored, left and right swap.
 *
 * <p>The main block's block entity holds the loot; using any block opens it, and only it feeds a comparator. Every block
 * has a block entity of the same kind, so that whichever ends up main after a structure is mirrored knows its kind.
 * Each block's outline is the whole crate; its collision is its own share, and each draws its own quarter (one model
 * per part: a model reaching past its block would take its neighbours' light and vanish with its own block's section).
 * It goes up only where all four fit; anything that takes one block away takes the rest (an explosion lets the loot out
 * once, by {@code explosionDropChance}); a block left without its partners (a structure cut through it,
 * {@code /setblock}) goes when a partner's place changes, or when used. World generation places a structure chunk by
 * chunk, so there a partner not there yet does not count. A mirrored structure makes another block the main one: the
 * one that was main forgets any loot it had (keep the crates in a template unopened).
 */
public class LargeContainerBlock extends SearchContainerBlock {
    public static final MapCodec<LargeContainerBlock> CODEC = simpleCodec(LargeContainerBlock::new);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 3);

    private final Map<BlockState, VoxelShape> outlines = new HashMap<>();
    private final Map<BlockState, VoxelShape> collisions = new HashMap<>();

    public LargeContainerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0).setValue(WATERLOGGED, false));
        for (BlockState state : stateDefinition.getPossibleStates()) {
            int part = state.getValue(PART);
            VoxelShape outline = look(state).shapeFrom(state.getValue(FACING), right(part), back(part));
            outlines.put(state, outline);
            collisions.put(state, Shapes.join(outline, Shapes.block(), BooleanOp.AND).optimize());
        }
    }

    @Override
    protected MapCodec<LargeContainerBlock> codec() {
        return CODEC;
    }

    @Override
    public List<ContainerLook> looks() {
        return ContainerLook.LARGE;
    }

    /** One look so far: no property for it. */
    @Override
    public @Nullable EnumProperty<ContainerLook> lookProperty() {
        return null;
    }

    private static int right(int part) {
        return part & 1;
    }

    private static int back(int part) {
        return part >> 1;
    }

    /** Where part {@code part} of a crate whose main block is at {@code main} stands. */
    public static BlockPos partPos(BlockPos main, Direction facing, int part) {
        return main.relative(facing.getCounterClockWise(), right(part)).relative(facing.getOpposite(), back(part));
    }

    /** The main block of the crate {@code state} at {@code pos} belongs to. */
    public static BlockPos mainPos(BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        int part = state.getValue(PART);
        return pos.relative(facing.getCounterClockWise(), -right(part)).relative(facing.getOpposite(), -back(part));
    }

    /** Whether all four blocks of the crate {@code state} at {@code pos} belongs to are there. */
    public boolean whole(BlockGetter level, BlockPos pos, BlockState state) {
        BlockPos main = mainPos(pos, state);
        Direction facing = state.getValue(FACING);
        for (int part = 0; part < 4; part++) {
            if (!isPart(level.getBlockState(partPos(main, facing, part)), facing, part)) return false;
        }
        return true;
    }

    private boolean isPart(BlockState state, Direction facing, int part) {
        return state.is(this) && state.getValue(FACING) == facing && state.getValue(PART) == part;
    }

    @Override
    public List<BlockPos> reach(BlockPos pos, BlockState state) {
        BlockPos main = mainPos(pos, state);
        Direction facing = state.getValue(FACING);
        return List.of(main, partPos(main, facing, 1), partPos(main, facing, 2), partPos(main, facing, 3));
    }

    /** The main block, then the others that are there. */
    @Override
    public List<BlockPos> blocksOf(BlockGetter level, BlockPos pos, BlockState state) {
        BlockPos main = mainPos(pos, state);
        Direction facing = state.getValue(FACING);
        List<BlockPos> blocks = new ArrayList<>(4);
        for (int part = 0; part < 4; part++) {
            BlockPos at = partPos(main, facing, part);
            if (isPart(level.getBlockState(at), facing, part)) blocks.add(at);
        }
        return blocks;
    }

    @Override
    public @Nullable LootContainerBlockEntity container(Level level, BlockPos pos, BlockState state) {
        if (!whole(level, pos, state)) return null;
        return level.getBlockEntity(mainPos(pos, state)) instanceof LootContainerBlockEntity container ? container : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && !player.isSpectator() && !whole(level, pos, state)) {
            level.removeBlock(pos, false);
            return InteractionResult.CONSUME;
        }
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return state.getValue(PART) == 0 ? super.getAnalogOutputSignal(state, level, pos) : 0;
    }

    /** Facing away from the player, main block where they clicked, the rest to their right and away from them. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos main = context.getClickedPos();
        Direction facing = context.getHorizontalDirection().getOpposite();
        for (int part = 1; part < 4; part++) {
            BlockPos at = partPos(main, facing, part);
            if (!level.getWorldBorder().isWithinBounds(at) || !level.getBlockState(at).canBeReplaced(context)) return null;
        }
        return defaultBlockState().setValue(FACING, facing).setValue(WATERLOGGED, inWater(level, main));
    }

    /**
     * Puts up the other three blocks, and gives each the main block's kind. The item's {@code block_state} may have
     * turned it or named another part after the room was checked: then it looks again, and if it is not the main block
     * or the room is not there, the block it put down goes.
     */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        boolean room = state.getValue(PART) == 0;
        for (int part = 1; part < 4 && room; part++) {
            BlockPos at = partPos(pos, facing, part);
            room = level.getWorldBorder().isWithinBounds(at) && level.getBlockState(at).canBeReplaced();
        }
        if (!room) {
            level.removeBlock(pos, false);
            return;
        }
        for (int part = 1; part < 4; part++) {
            BlockPos at = partPos(pos, facing, part);
            level.setBlock(at, state.setValue(PART, part).setValue(WATERLOGGED, inWater(level, at)), Block.UPDATE_ALL);
        }
        shareKind(level, pos, state);
    }

    /** Gives every block of the crate the main block's kind and loot marks. */
    public static void shareKind(Level level, BlockPos main, BlockState state) {
        if (!(level.getBlockEntity(main) instanceof LootContainerBlockEntity container)) return;
        LootMarks marks = LootMarks.of(container);
        for (int part = 1; part < 4; part++) {
            if (level.getBlockEntity(partPos(main, state.getValue(FACING), part)) instanceof LootContainerBlockEntity other) {
                other.setType(container.type());
                if (!marks.isEmpty()) LootMarks.set(other, marks);
            }
        }
    }

    /**
     * A partner beside it gone or changed: this block goes too (as a door's other half does). Not during world
     * generation (a {@code WorldGenRegion}, not a level): a structure goes in chunk by chunk, and the partner in the next
     * chunk is not there yet.
     */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos,
                                     BlockPos neighbourPos) {
        BlockState updated = super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
        if (!(level instanceof Level)) return updated;
        BlockPos main = mainPos(pos, state);
        Direction facing = state.getValue(FACING);
        for (int part = 0; part < 4; part++) {
            if (partPos(main, facing, part).equals(neighbourPos) && !isPart(neighbour, facing, part)) {
                return state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
            }
        }
        return updated;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(PART, state.getValue(PART) ^ 1);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return outlines.get(state);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return collisions.get(state);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return collisions.get(state);
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return collisions.get(state);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !Block.isShapeFullBlock(collisions.get(state)) && !state.getValue(WATERLOGGED);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, WATERLOGGED);
    }
}
