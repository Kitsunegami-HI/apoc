package dev.apoc.meme;

import com.mojang.serialization.MapCodec;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One head owns both halves' water. The foot has neither storage nor loot. */
public final class TubBlock extends HorizontalDirectionalBlock implements EntityBlock {
    private static final MapCodec<TubBlock> CODEC = simpleCodec(TubBlock::new);
    public static final EnumProperty<BedPart> PART = BlockStateProperties.BED_PART;
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 12, 16);
    private static final VoxelShape[] CAT_SHAPES = new VoxelShape[4];

    static {
        for (Direction join : Direction.Plane.HORIZONTAL) {
            VoxelShape basin = box(join == Direction.WEST ? 0 : 2, 4, join == Direction.NORTH ? 0 : 2,
                    join == Direction.EAST ? 16 : 14, 12, join == Direction.SOUTH ? 16 : 14);
            CAT_SHAPES[join.get2DDataValue()] = Shapes.join(SHAPE, basin, BooleanOp.ONLY_FIRST);
        }
    }

    public TubBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PART, BedPart.FOOT).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<TubBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext collision && collision.getEntity() instanceof Cat) {
            Direction facing = state.getValue(FACING);
            Direction join = state.getValue(PART) == BedPart.FOOT ? facing : facing.getOpposite();
            return CAT_SHAPES[join.get2DDataValue()];
        }
        return SHAPE;
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof Cat cat) || !cat.isAlive()) return;
        Direction facing = state.getValue(FACING);
        BlockPos head = state.getValue(PART) == BedPart.HEAD ? pos : pos.relative(facing);
        if (!(level.getBlockEntity(head) instanceof Tub tub) || tub.amount() == 0 || tub.ready()) return;
        // Check the cat's feet. Its bounding box can also touch the tub from outside.
        double dx = cat.getX() - head.getX() - .5;
        double dz = cat.getZ() - head.getZ() - .5;
        double along = -(dx * facing.getStepX() + dz * facing.getStepZ());
        double across = dx * facing.getStepZ() - dz * facing.getStepX();
        double height = cat.getY() - head.getY();
        if (along > -.375 && along < 1.375 && Math.abs(across) < .375 && height >= .25 && height < tub.surface())
            tub.infuseCat();
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == BedPart.HEAD ? new Tub(pos, state) : null;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        BlockPos head = context.getClickedPos().relative(facing);
        Level level = context.getLevel();
        return level.getWorldBorder().isWithinBounds(head) && level.getBlockState(head).canBeReplaced(context)
                ? defaultBlockState().setValue(FACING, facing) : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide) {
            level.setBlock(pos.relative(state.getValue(FACING)), state.setValue(PART, BedPart.HEAD), UPDATE_ALL);
            level.blockUpdated(pos, Blocks.AIR);
            state.updateNeighbourShapes(level, pos, UPDATE_ALL);
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbour,
                                     LevelAccessor level, BlockPos pos, BlockPos adjacent) {
        Direction facing = state.getValue(FACING);
        Direction join = state.getValue(PART) == BedPart.FOOT ? facing : facing.getOpposite();
        if (side != join) return super.updateShape(state, side, neighbour, level, pos, adjacent);
        return neighbour.is(this) && neighbour.getValue(FACING) == facing && neighbour.getValue(PART) != state.getValue(PART)
                ? state : Blocks.AIR.defaultBlockState();
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && state.getValue(PART) == BedPart.FOOT) {
            BlockPos head = pos.relative(state.getValue(FACING));
            BlockState other = level.getBlockState(head);
            if (other.is(this) && other.getValue(PART) == BedPart.HEAD && other.getValue(FACING) == state.getValue(FACING))
                level.setBlock(head, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        boolean fill = stack.is(Items.WATER_BUCKET);
        boolean draw = stack.is(Items.GLASS_BOTTLE);
        if (!fill && !draw && !stack.isEmpty()) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        BlockPos head = state.getValue(PART) == BedPart.HEAD ? pos : pos.relative(state.getValue(FACING));
        if (!(level.getBlockEntity(head) instanceof Tub tub) || player.isSpectator()) return ItemInteractionResult.FAIL;
        if (fill) {
            if (tub.amount() != 0 || !PlayerActionEvent.allowed(player, ApocMeme.id("fill_tub")) || !tub.fill())
                return ItemInteractionResult.FAIL;
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, Items.BUCKET.getDefaultInstance()));
            level.playSound(null, head, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS);
        } else if (draw) {
            if (!tub.ready() || !PlayerActionEvent.allowed(player, ApocMeme.id("bottle"))) return ItemInteractionResult.FAIL;
            ItemStack bottle = tub.draw();
            if (bottle.isEmpty()) return ItemInteractionResult.FAIL;
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, bottle, false));
            level.playSound(null, head, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS);
        } else {
            if (tub.amount() == 0 || !PlayerActionEvent.allowed(player, ApocMeme.id("bathe")) || !BathSeat.enter(player, tub))
                return ItemInteractionResult.FAIL;
            level.playSound(null, head, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, .45f, 1.1f);
        }
        return ItemInteractionResult.CONSUME;
    }
}
