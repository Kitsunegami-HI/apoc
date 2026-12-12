package dev.apoc.facility.weapon;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.facility.military.MilitaryBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The 26 structural shell, floor, and hatch cells around a {@link BallTurretBlock} core ({@code 3x3x3} volume).
 * Renders invisibly because the core block entity renders the multi-part turret geometry.
 */
public class BallTurretPartBlock extends Block {
    public static final MapCodec<BallTurretPartBlock> CODEC = simpleCodec(BallTurretPartBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty HANGING = BooleanProperty.create("hanging");
    public static final IntegerProperty LX = IntegerProperty.create("lx", 0, 2);
    public static final IntegerProperty LY = IntegerProperty.create("ly", 0, 2);
    public static final IntegerProperty LZ = IntegerProperty.create("lz", 0, 2);

    private static final VoxelShape[][][][][] COLLISION = new VoxelShape[2][4][3][3][3];
    private static final VoxelShape[][][][][] OUTLINE = new VoxelShape[2][4][3][3][3];

    static {
        for (int h = 0; h < 2; h++) {
            boolean hanging = h == 1;
            for (int lx = 0; lx < 3; lx++) {
                for (int ly = 0; ly < 3; ly++) {
                    for (int lz = 0; lz < 3; lz++) {
                        VoxelShape northCol = buildCollision(hanging, lx, ly, lz);
                        VoxelShape northOut = buildOutline(hanging, lx, ly, lz, northCol);
                        for (Direction dir : Direction.Plane.HORIZONTAL) {
                            int d = dir.get2DDataValue();
                            COLLISION[h][d][lx][ly][lz] = VoxelShapes.rotateHorizontal(northCol, dir);
                            OUTLINE[h][d][lx][ly][lz] = VoxelShapes.rotateHorizontal(northOut, dir);
                        }
                    }
                }
            }
        }
    }

    public BallTurretPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HANGING, false)
                .setValue(LX, 1)
                .setValue(LY, 0)
                .setValue(LZ, 1));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HANGING, LX, LY, LZ);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        boolean hanging = state.getValue(HANGING);
        int lx = state.getValue(LX);
        int ly = state.getValue(LY);
        int lz = state.getValue(LZ);
        if (!hanging && lx == 1 && lz == 2 && (ly == 0 || ly == 1)
                && level != null
                && level.getBlockEntity(corePos(pos, state)) instanceof BallTurretBlockEntity be
                && be.seat() != null) {
            // While the turret is manned and rotating, seal the rear doorway so no one walks through the spinning wall.
            return COLLISION[1][state.getValue(FACING).get2DDataValue()][1][ly][2];
        }
        return COLLISION[hanging ? 1 : 0][state.getValue(FACING).get2DDataValue()][lx][ly][lz];
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE[state.getValue(HANGING) ? 1 : 0][state.getValue(FACING).get2DDataValue()]
                [state.getValue(LX)][state.getValue(LY)][state.getValue(LZ)];
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return getCollisionShape(state, null, BlockPos.ZERO, CollisionContext.empty()).isEmpty();
    }

    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return state.getValue(HANGING)
                && state.getValue(LX) == 1
                && state.getValue(LZ) == 1
                && (state.getValue(LY) == 0 || state.getValue(LY) == 2);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(LX) != 1 || state.getValue(LY) != 0 || state.getValue(LZ) != 1) {
            return InteractionResult.PASS;
        }
        BlockPos corePos = corePos(pos, state);
        BlockState coreState = level.getBlockState(corePos);
        if (!(coreState.getBlock() instanceof BallTurretBlock)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer gunner) {
            BallTurretSeat.man(gunner, corePos, coreState);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            BallTurretBlock.removeAll(level, corePos(pos, state));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(state.getValue(HANGING)
                ? MilitaryBlocks.ARK_AA_TURRET_UNDERSLUNG.get()
                : MilitaryBlocks.ARK_AA_TURRET.get());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        BlockState rotated = rotate(state, mirror.getRotation(state.getValue(FACING)));
        return rotated.setValue(LX, 2 - rotated.getValue(LX));
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    /** Computes the center {@link BallTurretBlock} position from any part cell. */
    public static BlockPos corePos(BlockPos partPos, BlockState state) {
        Direction front = state.getValue(FACING);
        Direction right = front.getClockWise();
        int ox = state.getValue(LX) - 1;
        int oy = state.getValue(LY) - 1;
        int oz = state.getValue(LZ) - 1;
        return partPos.relative(right, -ox).relative(Direction.UP, -oy).relative(front, oz);
    }

    private static VoxelShape buildCollision(boolean hanging, int lx, int ly, int lz) {
        if (lx == 1 && ly == 1 && lz == 1) return Shapes.empty();
        if (ly == 0) {
            if (lx == 1 && lz == 1) {
                return Block.box(0, 0, 0, 16, 2, 16);
            }
            if (lx == 1 && lz == 2) {
                return hanging
                        ? Shapes.or(Block.box(0, 0, 0, 16, 2, 10), Block.box(0, 2, 6, 16, 16, 12))
                        : Block.box(0, 0, 0, 16, 2, 16);
            }
            if (lx == 1 && lz == 0) {
                return Shapes.or(Block.box(0, 0, 6, 16, 2, 16), Block.box(0, 2, 4, 16, 16, 10));
            }
            if (lx == 0 && lz == 1) {
                return Shapes.or(Block.box(6, 0, 0, 16, 2, 16), Block.box(4, 2, 0, 10, 16, 16));
            }
            if (lx == 2 && lz == 1) {
                return Shapes.or(Block.box(0, 0, 0, 10, 2, 16), Block.box(6, 2, 0, 12, 16, 16));
            }
            return cornerBevel(lx, lz, 0, 16);
        }
        if (ly == 1) {
            if (lx == 1 && lz == 2) {
                return hanging ? Block.box(0, 0, 6, 16, 16, 12) : Shapes.empty();
            }
            if (lx == 1 && lz == 0) return Block.box(0, 0, 4, 16, 16, 10);
            if (lx == 0 && lz == 1) return Block.box(4, 0, 0, 10, 16, 16);
            if (lx == 2 && lz == 1) return Block.box(6, 0, 0, 12, 16, 16);
            return cornerBevel(lx, lz, 0, 16);
        }
        // ly == 2
        if (lx == 1 && lz == 1) {
            return hanging ? Shapes.empty() : Block.box(0, 10, 0, 16, 16, 16);
        }
        if (lx == 1 && lz == 2) {
            return hanging ? Block.box(0, 0, 6, 16, 16, 12) : Block.box(0, 8, 6, 16, 16, 12);
        }
        if (lx == 1 && lz == 0) {
            return Shapes.or(Block.box(0, 0, 4, 16, 12, 10), Block.box(0, 10, 10, 16, 16, 16));
        }
        if (lx == 0 && lz == 1) {
            return Shapes.or(Block.box(4, 0, 0, 10, 12, 16), Block.box(10, 10, 0, 16, 16, 16));
        }
        if (lx == 2 && lz == 1) {
            return Shapes.or(Block.box(6, 0, 0, 12, 12, 16), Block.box(0, 10, 0, 6, 16, 16));
        }
        return cornerBevel(lx, lz, 0, 12);
    }

    private static VoxelShape buildOutline(boolean hanging, int lx, int ly, int lz, VoxelShape collision) {
        if (ly == 0 && lx == 1 && lz == 1) {
            return Shapes.or(collision, Block.box(3, 2, 4, 13, 16, 14));
        }
        if (ly == 1 && lx == 1 && lz == 2 && !hanging) {
            return Shapes.or(Block.box(0, 0, 12, 2, 16, 16), Block.box(14, 0, 12, 16, 16, 16));
        }
        if (ly == 2 && lx == 1 && lz == 1 && hanging) {
            return Shapes.or(
                    Block.box(0, 12, 0, 16, 16, 2),
                    Block.box(0, 12, 14, 16, 16, 16),
                    Block.box(0, 12, 2, 2, 16, 14),
                    Block.box(14, 12, 2, 16, 16, 14));
        }
        return collision;
    }

    private static VoxelShape cornerBevel(int lx, int lz, double minY, double maxY) {
        double minX = lx == 0 ? 8 : 0;
        double maxX = lx == 0 ? 16 : 8;
        double minZ = lz == 0 ? 8 : 0;
        double maxZ = lz == 0 ? 16 : 8;
        return Block.box(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
