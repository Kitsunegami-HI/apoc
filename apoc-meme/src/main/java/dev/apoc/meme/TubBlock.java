package dev.apoc.meme;

import com.mojang.serialization.MapCodec;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The head owns the water. Only the directly mined half receives the player's tool for loot. */
public final class TubBlock extends HorizontalDirectionalBlock implements EntityBlock {
    private static final TagKey<EntityType<?>> GUNFIRE = TagKey.create(Registries.ENTITY_TYPE, ApocMeme.id("gunfire"));
    private static final MapCodec<TubBlock> CODEC = simpleCodec(TubBlock::new);
    public static final EnumProperty<BedPart> PART = BlockStateProperties.BED_PART;
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 12, 16);
    /** Hollow to anything solid, by the way to the other half: solid through, it kept every shot and blast off the bather. */
    private static final VoxelShape[] BASINS = new VoxelShape[4];

    static {
        for (Direction join : Direction.Plane.HORIZONTAL) {
            VoxelShape basin = box(join == Direction.WEST ? 0 : 2, 4, join == Direction.NORTH ? 0 : 2,
                    join == Direction.EAST ? 16 : 14, 12, join == Direction.SOUTH ? 16 : 14);
            BASINS[join.get2DDataValue()] = Shapes.join(SHAPE, basin, BooleanOp.ONLY_FIRST);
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
        Direction facing = state.getValue(FACING);
        Direction join = state.getValue(PART) == BedPart.FOOT ? facing : facing.getOpposite();
        return BASINS[join.get2DDataValue()];
    }

    // Only companions use the bed hooks. Do not tag the tub as a bed or change player sleep / respawn.
    @Override
    public boolean isBed(BlockState state, BlockGetter level, BlockPos pos, LivingEntity sleeper) {
        return sleeper != null && !(sleeper instanceof Player) && state.getValue(PART) == BedPart.HEAD;
    }

    @Override
    public void setBedOccupied(BlockState state, Level level, BlockPos pos, LivingEntity sleeper, boolean occupied) {
        if (!level.isClientSide && !occupied && level.getBlockEntity(pos) instanceof Tub tub) tub.guest.leave(sleeper);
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
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && projectile.getType().is(GUNFIRE))
            level.destroyBlock(hit.getBlockPos(), false, projectile);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!level.isClientSide && !next.is(this) && level.getBlockEntity(pos) instanceof Tub tub)
            BathSeat.empty(tub);
        super.onRemove(state, level, pos, next, moving);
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
