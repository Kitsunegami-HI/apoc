package dev.apoc.facility.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.facility.military.MilitaryBlocks;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Core center block of a {@code 3x3x3} Ark Twin AA Ball Turret (upright deck mount or underslung belly mount).
 * Holds the {@link BallTurretBlockEntity} and spawns 26 {@link BallTurretPartBlock} shell cells around itself.
 */
public class BallTurretBlock extends Block implements EntityBlock {
    public static final MapCodec<BallTurretBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.BOOL.fieldOf("hanging").forGetter(BallTurretBlock::hanging),
            propertiesCodec()).apply(instance, BallTurretBlock::new));

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape CHAIR_NORTH = Block.box(3, 0, 6, 13, 12, 14);
    private static final VoxelShape[] CHAIR_BY_DIR = new VoxelShape[4];
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    static {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            CHAIR_BY_DIR[dir.get2DDataValue()] = VoxelShapes.rotateHorizontal(CHAIR_NORTH, dir);
        }
    }

    private final boolean hanging;

    public BallTurretBlock(boolean hanging, Properties properties) {
        super(properties);
        this.hanging = hanging;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public boolean hanging() {
        return hanging;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CHAIR_BY_DIR[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return true;
    }

    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return hanging;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer gunner) {
            BallTurretSeat.man(gunner, pos, state);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BallTurretBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != FixedWeapons.BALL_TURRET.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> BallTurretBlockEntity.serverTick(lvl, pos, st, (BallTurretBlockEntity) be);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            removeAll(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state : rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    /** Places the 26 surrounding {@link BallTurretPartBlock} shell cells around {@code core}. */
    public static void placeParts(Level level, BlockPos core, Direction facing, boolean hanging) {
        Direction right = facing.getClockWise();
        BlockState base = MilitaryBlocks.ARK_AA_TURRET_PART.get().defaultBlockState()
                .setValue(BallTurretPartBlock.FACING, facing)
                .setValue(BallTurretPartBlock.HANGING, hanging);
        for (int lx = 0; lx < 3; lx++) {
            for (int ly = 0; ly < 3; ly++) {
                for (int lz = 0; lz < 3; lz++) {
                    if (lx == 1 && ly == 1 && lz == 1) continue;
                    BlockPos cell = core.relative(right, lx - 1).relative(Direction.UP, ly - 1).relative(facing, 1 - lz);
                    BlockState part = base
                            .setValue(BallTurretPartBlock.LX, lx)
                            .setValue(BallTurretPartBlock.LY, ly)
                            .setValue(BallTurretPartBlock.LZ, lz);
                    level.setBlock(cell, part, Block.UPDATE_ALL);
                }
            }
        }
    }

    /** Removes all 27 cells of the turret centered at {@code core} without recursion or stray drops. */
    public static void removeAll(Level level, BlockPos core) {
        if (level.isClientSide || REMOVING.get()) return;
        REMOVING.set(true);
        try {
            if (level.getBlockEntity(core) instanceof BallTurretBlockEntity be && be.seat() != null) {
                be.seat().discard();
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos cell = core.offset(dx, dy, dz);
                        Block block = level.getBlockState(cell).getBlock();
                        if (block instanceof BallTurretBlock || block instanceof BallTurretPartBlock) {
                            level.removeBlock(cell, false);
                        }
                    }
                }
            }
        } finally {
            REMOVING.set(false);
        }
    }
}
