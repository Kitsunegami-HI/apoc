package dev.apoc.ark.battery;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The facing of a machine is the direction of its muzzle, intake or nozzle.
 * A mounting point is the floor beneath the operator, or the middle of the engine bed. */
public final class DeckMachine extends HorizontalDirectionalBlock implements EntityBlock {
    private static final MapCodec<DeckMachine> CODEC = simpleCodec(DeckMachine::new);
    static final VoxelShape FLOOR = Block.box(0, 0, 0, 16, 4, 16);
    private static final VoxelShape CHAIR = Shapes.or(FLOOR, Block.box(1, 4, 2, 15, 16, 15));

    public DeckMachine(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<DeckMachine> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    enum Outline { SOLID, FLOOR, CLEAR, BORE, SHOULDER }

    record Cell(int x, int y, int z, Outline shape) {
        BlockPos at(BlockPos origin, Direction front) {
            return origin.relative(front.getClockWise(), x).relative(front, -z).above(y);
        }
    }

    enum Plan {
        GUN(3, 8, 3, 5), ENGINE(1, 2, 2, 3), THRUSTER(1, 2, 1, 3);

        final List<Cell> cells;

        Plan(int half, int forward, int aft, int height) {
            List<Cell> parts = new ArrayList<>();
            for (int y = 0; y < height; y++) {
                for (int z = -forward; z <= aft; z++) {
                    for (int x = -half; x <= half; x++) {
                        if (x == 0 && y == 0 && z == 0) continue;
                        Outline shape = half == 3 ? gunCell(x, y, z) : Outline.SOLID;
                        if (shape != null) parts.add(new Cell(x, y, z, shape));
                    }
                }
            }
            cells = List.copyOf(parts);
        }

        private static @Nullable Outline gunCell(int x, int y, int z) {
            int u = Math.abs(x);
            if (z < -3) return x == 0 && y == 2 ? Outline.BORE : null;
            if (u == 3) return y >= 1 && y <= 3 && Math.abs(z) <= 2 ? Outline.SHOULDER : null;
            if (z == -3 && (u > 1 || y == 0 || y == 4)) return null;
            if (y == 0) return u <= 1 && z >= -1 ? Outline.FLOOR : Outline.SOLID;
            if (y == 4) return u <= 1 && z < 3 ? Outline.SOLID : null;
            if (u <= 1 && z >= -1 && y <= 3) return Outline.CLEAR;
            return Outline.SOLID;
        }
    }

    static Plan plan(BlockState state) {
        if (state.is(Machinery.MAIN_GUN.get())) return Plan.GUN;
        return state.is(Machinery.ENGINE.get()) ? Plan.ENGINE : Plan.THRUSTER;
    }

    /** Builder item and hull template use precisely the same clearance and placement rules. */
    private static boolean fits(Level level, BlockPos center, BlockState state, @Nullable BlockPlaceContext context) {
        Direction front = state.getValue(FACING);
        Plan plan = plan(state);
        for (int i = 0; i < plan.cells.size(); i++) {
            Cell cell = plan.cells.get(i);
            BlockPos p = cell.at(center, front);
            if (!level.isInWorldBounds(p) || !level.getWorldBorder().isWithinBounds(p)
                    || context != null && !level.isLoaded(p) || !level.getBlockState(p).canBeReplaced()
                    || !level.getFluidState(p).isEmpty()) return false;
            if (context == null) continue;
            Player player = context.getPlayer();
            if (player != null && (!level.mayInteract(player, p) || !player.mayUseItemAt(p.relative(context.getClickedFace().getOpposite()),
                    context.getClickedFace(), context.getItemInHand()))) return false;
            if (!level.isUnobstructed(MachinePart.panel(plan, i, front), p, CollisionContext.empty())) return false;
        }
        return true;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection());
        return fits(context.getLevel(), context.getClickedPos(), state, context) ? state : null;
    }

    public boolean install(Level level, BlockPos center, Direction front) {
        BlockState state = defaultBlockState().setValue(FACING, front);
        if (!fits(level, center, state, null)) return false;
        if (!level.setBlock(center, state, UPDATE_CLIENTS)) return false;
        setPlacedBy(level, center, state, null, ItemStack.EMPTY);
        return true;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        Direction front = state.getValue(FACING);
        Plan plan = plan(state);
        for (int i = 0; i < plan.cells.size(); i++) {
            level.setBlock(plan.cells.get(i).at(pos, front), MachinePart.panel(plan, i, front), UPDATE_ALL);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        super.onRemove(state, level, pos, next, moved);
        if (level.isClientSide || state == next) return;
        Direction front = state.getValue(FACING);
        Plan plan = plan(state);
        for (int i = 0; i < plan.cells.size(); i++) {
            BlockPos p = plan.cells.get(i).at(pos, front);
            if (level.getBlockState(p) == MachinePart.panel(plan, i, front)) level.removeBlock(p, false);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (plan(state) != Plan.GUN) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && !WatchSeat.sit(sp, pos)) return InteractionResult.FAIL;
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return plan(state) == Plan.GUN ? CHAIR : Shapes.block();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return plan(state) == Plan.GUN ? FLOOR : Shapes.block();
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != Machinery.MACHINE.get() || plan(state) != Plan.GUN) return null;
        return (l, pos, s, be) -> MachineEntity.cycle((ServerLevel) l, pos, (MachineEntity) be);
    }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return rotate(s, m.getRotation(s.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new MachineEntity(pos, state); }
}
