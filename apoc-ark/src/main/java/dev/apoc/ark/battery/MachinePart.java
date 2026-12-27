package dev.apoc.ark.battery;

import com.mojang.serialization.MapCodec;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A cell of a mounted machine. Empty space reserved for the operator has no outline or collision. */
public final class MachinePart extends HorizontalDirectionalBlock {
    private static final MapCodec<MachinePart> CODEC = simpleCodec(MachinePart::new);
    private static final DeckMachine.Plan[] PLANS = DeckMachine.Plan.values();
    private static final IntegerProperty PART = IntegerProperty.create("part", 0,
            Arrays.stream(PLANS).mapToInt(p -> p.cells.size()).sum() - 1);
    private static final VoxelShape BORE_X = Block.box(0, 2, 2, 16, 14, 14);
    private static final VoxelShape BORE_Z = Block.box(2, 2, 0, 14, 14, 16);

    public MachinePart(Properties properties) {
        super(properties);
    }

    @Override protected MapCodec<MachinePart> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(PART, FACING); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    static BlockState panel(DeckMachine.Plan plan, int i, Direction front) {
        for (DeckMachine.Plan before : PLANS) {
            if (before == plan) break;
            i += before.cells.size();
        }
        return Machinery.PART.get().defaultBlockState().setValue(PART, i).setValue(FACING, front);
    }

    private static DeckMachine.Plan plan(BlockState state) {
        int id = state.getValue(PART);
        for (DeckMachine.Plan plan : PLANS) {
            id -= plan.cells.size();
            if (id < 0) return plan;
        }
        throw new IllegalStateException();
    }

    private static DeckMachine.Cell cell(BlockState state) {
        int id = state.getValue(PART);
        for (DeckMachine.Plan plan : PLANS) {
            if (id < plan.cells.size()) return plan.cells.get(id);
            id -= plan.cells.size();
        }
        throw new IllegalStateException();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (level.isClientSide || state == next) return;
        Direction front = state.getValue(FACING);
        BlockPos core = pos.subtract(cell(state).at(BlockPos.ZERO, front));
        BlockState other = level.getBlockState(core);
        if (other.getBlock() instanceof DeckMachine && DeckMachine.plan(other) == plan(state) && other.getValue(FACING) == front)
            level.removeBlock(core, false);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (cell(state).shape()) {
            case CLEAR -> backrest(state);
            case FLOOR -> DeckMachine.FLOOR;
            case BORE -> state.getValue(FACING).getAxis() == Direction.Axis.X ? BORE_X : BORE_Z;
            default -> Shapes.block();
        };
    }

    // The back of the operator's seat extends above the core and slightly into the aisle.
    // It is selectable from the entrance, without putting a collision box through the rider.
    private static VoxelShape backrest(BlockState state) {
        var c = cell(state);
        if (c.x() != 0 || c.z() < 0 || c.z() > 1 || c.y() > 2) return Shapes.empty();
        int low = c.z() == 0 ? 12 : 0, high = c.z() == 0 ? 16 : 3;
        int h = c.y() == 1 ? 16 : 2;
        return switch (state.getValue(FACING)) {
            case SOUTH -> Block.box(2, 0, 16 - high, 14, h, 16 - low);
            case EAST -> Block.box(16 - high, 0, 2, 16 - low, h, 14);
            case WEST -> Block.box(low, 0, 2, high, h, 14);
            default -> Block.box(2, 0, low, 14, h, high);
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return cell(state).shape() == DeckMachine.Outline.CLEAR ? Shapes.empty() : getShape(state, level, pos, ctx);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (cell(state).shape() != DeckMachine.Outline.CLEAR || backrest(state).isEmpty()) return InteractionResult.PASS;
        BlockPos origin = pos.subtract(cell(state).at(BlockPos.ZERO, state.getValue(FACING)));
        if (!level.getBlockState(origin).is(Machinery.MAIN_GUN.get())) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer sp && !WatchSeat.sit(sp, origin)) return InteractionResult.FAIL;
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(switch (plan(state)) {
            case GUN -> Machinery.MAIN_GUN.get();
            case THRUSTER -> Machinery.THRUSTER.get();
            case ENGINE -> Machinery.ENGINE.get();
        });
    }

    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) {
        if (m == Mirror.NONE) return s;
        DeckMachine.Cell c = cell(s);
        DeckMachine.Plan p = plan(s);
        int i = p.cells.indexOf(new DeckMachine.Cell(-c.x(), c.y(), c.z(), c.shape()));
        return panel(p, i, m.mirror(s.getValue(FACING)));
    }
}
