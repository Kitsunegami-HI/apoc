package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.cabin.CabinLifts;
import dev.apoc.ark.chart.ChartTables;
import dev.apoc.ark.ferry.FerryDesks;
import dev.apoc.ark.ship.HullRepairs;
import dev.apoc.ark.voyage.Fuel;
import dev.apoc.ark.warehouse.DeliveryMenu;
import dev.apoc.ark.warehouse.Warehouse;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A block with a front, placed facing whoever places it, and something to open when it is used. */
public abstract class FacingBlock extends HorizontalDirectionalBlock {
    protected FacingBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    /** {@code player} used the block at {@code pos}. */
    protected abstract void open(ServerPlayer player, BlockPos pos);

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp) open(sp, pos);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    /** Opens whoever uses it their own {@link Warehouse}, aboard the ark or in a safehouse that is on. */
    public static final class WarehouseCabinet extends FacingBlock {
        public static final MapCodec<WarehouseCabinet> CODEC = simpleCodec(WarehouseCabinet::new);

        public WarehouseCabinet(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<WarehouseCabinet> codec() {
            return CODEC;
        }

        @Override
        protected void open(ServerPlayer player, BlockPos pos) {
            Warehouse.open(player, pos);
        }
    }

    /** Sends things to the player's own {@link Warehouse} for money, wherever it stands; nothing comes out of it. */
    public static final class DeliveryMachine extends FacingBlock {
        public static final MapCodec<DeliveryMachine> CODEC = simpleCodec(DeliveryMachine::new);

        public DeliveryMachine(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<DeliveryMachine> codec() {
            return CODEC;
        }

        @Override
        protected void open(ServerPlayer player, BlockPos pos) {
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new DeliveryMenu(id, inventory, ContainerLevelAccess.create(p.level(), pos)),
                    Component.translatable("block.apoc_ark.delivery_machine")));
        }
    }

    /** Where the ferry at the berth nearest it is sent to the camp or a safehouse ({@link FerryDesks}). */
    public static final class FerryDesk extends FacingBlock {
        public static final MapCodec<FerryDesk> CODEC = simpleCodec(FerryDesk::new);
        private static final VoxelShape NORTH = Block.box(0, 0, 2, 16, 14, 16), SOUTH = Block.box(0, 0, 0, 16, 14, 14),
                WEST = Block.box(2, 0, 0, 16, 14, 16), EAST = Block.box(0, 0, 0, 14, 14, 16);

        public FerryDesk(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<FerryDesk> codec() {
            return CODEC;
        }

        /** A block deep at the back, less in front, and not quite a block tall: the model ferry over it has no body. */
        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return switch (state.getValue(FACING)) {
                case SOUTH -> SOUTH;
                case WEST -> WEST;
                case EAST -> EAST;
                default -> NORTH;
            };
        }

        @Override
        protected void open(ServerPlayer player, BlockPos pos) {
            FerryDesks.open(player, pos);
        }
    }

    /**
     * The chart table: used, it opens the chart ({@link ChartTables}); fuel used on it goes into the ark's tank
     * ({@link Fuel#refuel}).
     */
    public static final class ChartTable extends FacingBlock {
        public static final MapCodec<ChartTable> CODEC = simpleCodec(ChartTable::new);
        private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 14, 16);

        public ChartTable(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<ChartTable> codec() {
            return CODEC;
        }

        /** Not quite a block tall: the model ark over it has no body. */
        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                                  BlockHitResult hit) {
            if (Fuel.each(stack) <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player instanceof ServerPlayer sp) Fuel.refuel(sp, hand);
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }

        @Override
        protected void open(ServerPlayer player, BlockPos pos) {
            ChartTables.open(player, pos);
        }
    }

    /**
     * The cabin lift ({@link CabinLifts}): used, it opens the lift's screen, to go up to one's own cabin or a friend's,
     * back down, grow the cabin and keep its guest list.
     */
    public static final class CabinLift extends FacingBlock {
        public static final MapCodec<CabinLift> CODEC = simpleCodec(CabinLift::new);

        public CabinLift(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<CabinLift> codec() {
            return CODEC;
        }

        @Override
        protected void open(ServerPlayer player, BlockPos pos) {
            CabinLifts.open(player, pos);
        }
    }

    /** The repair station ({@link HullRepairs}): used, it opens its screen, to see how the ark's modules stand and repair them. */
    public static final class RepairStation extends FacingBlock {
        public static final MapCodec<RepairStation> CODEC = simpleCodec(RepairStation::new);

        public RepairStation(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<RepairStation> codec() {
            return CODEC;
        }

        @Override
        protected void open(ServerPlayer player, BlockPos pos) {
            HullRepairs.open(player, pos);
        }
    }
}
