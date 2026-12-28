package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.chart.ChartTables;
import dev.apoc.ark.voyage.Fuel;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The bridge's central chart and the three-wide repeaters. Only the centre has an item.
 * The server always checks reach against the panel actually touched, even from a corner. */
public abstract class BridgeStation extends FacingBlock {
    private static final int REPEATER_LEFT = 25, REPEATER_RIGHT = 26;
    private static final int[] TABLE_PANELS = IntStream.range(0, 25).filter(i -> i != 12).toArray();
    private static final int[] CONSOLE_PANELS = {REPEATER_LEFT, REPEATER_RIGHT};
    private static final int[] NO_PANELS = {};
    private static final VoxelShape DECK = Block.box(0, 0, 0, 16, 14, 16);

    protected BridgeStation(Properties properties) {
        super(properties);
    }

    public static final class Table extends BridgeStation implements EntityBlock {
        private static final MapCodec<Table> CODEC = simpleCodec(Table::new);
        public static final BooleanProperty WIDE = BooleanProperty.create("wide");

        public Table(Properties properties) {
            super(properties);
            // Older ships have a single cell. Never expand over a player's build on load.
            registerDefaultState(defaultBlockState().setValue(WIDE, false));
        }

        @Override
        protected MapCodec<Table> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(WIDE);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Projector(pos, state);
        }
    }

    public static final class Projector extends BlockEntity {
        public Projector(BlockPos pos, BlockState state) {
            super(ArkBlocks.PROJECTOR.get(), pos, state);
        }
    }

    public static final class Console extends BridgeStation implements EntityBlock {
        private static final MapCodec<Console> CODEC = simpleCodec(Console::new);

        public Console(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<Console> codec() {
            return CODEC;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Projector(pos, state);
        }
    }

    /** Table cells are numbered across the north-facing plan from NW to SE, omitting 12 (the projector). */
    public static final class Wing extends BridgeStation {
        private static final MapCodec<Wing> CODEC = simpleCodec(Wing::new);
        public static final IntegerProperty PANEL = IntegerProperty.create("panel", 0, REPEATER_RIGHT);

        public Wing(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<Wing> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(PANEL);
        }

        @Override
        public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
            return new ItemStack(state.getValue(PANEL) < REPEATER_LEFT ? ArkBlocks.CHART_TABLE.get() : ArkBlocks.BRIDGE_CONSOLE.get());
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            if (mirror == Mirror.NONE) return state;
            int i = state.getValue(PANEL);
            return super.mirror(state, mirror).setValue(PANEL, i >= REPEATER_LEFT ? REPEATER_RIGHT + REPEATER_LEFT - i : i + 4 - 2 * (i % 5));
        }
    }

    private static BlockPos offset(int panel, Direction facing) {
        int x = panel < 25 ? panel % 5 - 2 : panel == REPEATER_LEFT ? -1 : 1;
        int z = panel < 25 ? panel / 5 - 2 : 0;
        return BlockPos.ZERO.relative(facing.getClockWise(), x).relative(facing, -z);
    }

    private static BlockState wing(int panel, Direction facing) {
        return ArkBlocks.BRIDGE_WING.get().defaultBlockState().setValue(Wing.PANEL, panel).setValue(FACING, facing);
    }

    private static boolean wide(BlockState state) {
        return state.is(ArkBlocks.CHART_TABLE.get()) && state.getValue(Table.WIDE);
    }

    public static boolean connected(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof BridgeStation)) return false;
        if (!state.is(ArkBlocks.BRIDGE_WING.get())) return true;
        BlockPos center = center(pos, state);
        return level.isLoaded(center) && belongs(state, level.getBlockState(center));
    }

    private static BlockPos center(BlockPos pos, BlockState wing) {
        return pos.subtract(offset(wing.getValue(Wing.PANEL), wing.getValue(FACING)));
    }

    private static boolean belongs(BlockState wing, BlockState core) {
        int i = wing.getValue(Wing.PANEL);
        return i != 12 && (i < 25 ? wide(core) : core.is(ArkBlocks.BRIDGE_CONSOLE.get()))
                && wing.getValue(FACING) == core.getValue(FACING);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = super.getStateForPlacement(ctx);
        if (this instanceof Table) {
            if (ctx.isSecondaryUseActive()) return state;
            state = state.setValue(Table.WIDE, true);
        }
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        Direction front = state.getValue(FACING);
        for (int i : panels(state)) {
            BlockPos at = ctx.getClickedPos().offset(offset(i, front));
            if (!level.isLoaded(at) || !level.getWorldBorder().isWithinBounds(at) || !level.getBlockState(at).canBeReplaced()
                    || !level.getFluidState(at).isEmpty()
                    || !level.isUnobstructed(wing(i, front), at, CollisionContext.empty())
                    || player != null && !level.mayInteract(player, at)) return null;
            BlockPos support = at.relative(ctx.getClickedFace().getOpposite());
            if (player != null && !player.mayUseItemAt(support, ctx.getClickedFace(), ctx.getItemInHand())) return null;
        }
        return state;
    }

    private static int[] panels(BlockState state) {
        if (wide(state)) return TABLE_PANELS;
        return state.is(ArkBlocks.BRIDGE_CONSOLE.get()) ? CONSOLE_PANELS : NO_PANELS;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        Direction front = state.getValue(FACING);
        for (int i : panels(state)) {
            level.setBlock(pos.offset(offset(i, front)), wing(i, front), Block.UPDATE_ALL);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        super.onRemove(state, level, pos, next, moved);
        if (level.isClientSide || state == next) return;
        if (this instanceof Wing) {
            BlockPos center = center(pos, state);
            if (belongs(state, level.getBlockState(center))) level.removeBlock(center, false);
            return;
        }
        Direction front = state.getValue(FACING);
        for (int i : panels(state)) {
            BlockPos at = pos.offset(offset(i, front));
            if (level.getBlockState(at) == wing(i, front)) level.removeBlock(at, false);
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (this instanceof Table) return state.getValue(Table.WIDE) ? PROJECTOR_SHAPE : DECK;
        if (this instanceof Wing && state.getValue(Wing.PANEL) < 25) {
            int i = state.getValue(Wing.PANEL);
            boolean outerX = i % 5 == 0 || i % 5 == 4;
            boolean outerZ = i / 5 == 0 || i / 5 == 4;
            if (!outerX && !outerZ) return PROJECTOR_SHAPE;
            if (outerX && outerZ) {
                BlockPos delta = offset(i, state.getValue(FACING));
                return CORNERS[(delta.getX() > 0 ? 1 : 0) + (delta.getZ() > 0 ? 2 : 0)];
            }
        }
        return Shapes.block();
    }

    private static final VoxelShape PROJECTOR_SHAPE = Block.box(0, 0, 0, 16, 13, 16);
    private static final VoxelShape[] CORNERS = new VoxelShape[4];
    static {
        for (int c = 0; c < 4; c++) {
            VoxelShape shape = Shapes.empty();
            for (int j = 0; j < 4; j++) {
                int cut = Math.max(0, 10 - j * 4);
                int z = c < 2 ? j * 4 : 12 - j * 4;
                shape = Shapes.or(shape, Block.box(c % 2 == 0 ? cut : 0, 0, z,
                        c % 2 == 0 ? 16 : 16 - cut, 16, z + 4));
            }
            CORNERS[c] = shape.optimize();
        }
    }

    @Override
    protected void open(ServerPlayer player, BlockPos pos) {
        if (connected(player.level(), pos)) ChartTables.open(player, pos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (Fuel.each(stack) <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayer sp && connected(level, pos)) Fuel.refuel(sp, hand);
        return ItemInteractionResult.sidedSuccess(level.isClientSide());
    }
}
