package dev.apoc.raid.loot;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What the loot container blocks share (#86): the block entity ({@link LootContainerBlockEntity}, its kind and loot),
 * opening it, the fixture rules of decided item 29 (no mining in survival, explosions break it and let out a little),
 * a facing, a {@link ContainerLook} and water. Each block fixes where it may stand and the looks it takes.
 */
public abstract class SearchContainerBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    protected SearchContainerBlock(Properties properties) {
        super(properties);
    }

    /** The looks this block takes, the default first. */
    public abstract List<ContainerLook> looks();

    /** This block's {@code look} property; null where it takes only one look (a property needs two values). */
    public abstract @Nullable EnumProperty<ContainerLook> lookProperty();

    public ContainerLook look(BlockState state) {
        EnumProperty<ContainerLook> property = lookProperty();
        return property == null ? looks().getFirst() : state.getValue(property);
    }

    /** The blocks of the container {@code pos} belongs to, the one that holds its loot first: its own, or a large one's four. */
    public List<BlockPos> blocksOf(BlockGetter level, BlockPos pos, BlockState state) {
        return List.of(pos);
    }

    /**
     * Where the container {@code state} at {@code pos} is of may have blocks, from the state alone (nothing is read):
     * its own; a large one's four. Who must not load chunks checks these are loaded before asking any more.
     */
    public List<BlockPos> reach(BlockPos pos, BlockState state) {
        return List.of(pos);
    }

    /** The container that opens when {@code pos} is used: its own block entity, or for a large one its main block's. */
    public @Nullable LootContainerBlockEntity container(Level level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof LootContainerBlockEntity container ? container : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        LootContainerBlockEntity container = container(level, pos, state);
        // A large one's main block may stand where the player may not use things (past the world border).
        if (player instanceof ServerPlayer serverPlayer && container != null && level.mayInteract(player, container.getBlockPos())) container.open(serverPlayer);
        return InteractionResult.CONSUME;
    }

    /** Blown up: each stack inside, searched or not, survives only by the config's {@code explosionDropChance}. */
    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (!level.isClientSide) {
            LootContainerBlockEntity container = container(level, pos, state);
            if (container != null) container.blowUp(level.getRandom());
        }
        super.onBlockExploded(state, level, pos, explosion);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        // Only what was searched drops (the block entity's container view); the rest is lost with it.
        Containers.dropContentsOnDestroy(state, newState, level, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Picked (creative middle click): the same block in the same look, of the same kind. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        ResourceLocation type = level.getBlockEntity(pos) instanceof LootContainerBlockEntity container ? container.type() : ContainerTypes.DEFAULT;
        return Loot.item(this, type, look(state));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LootContainerBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return look(state).shape(state.getValue(FACING));
    }

    /** The full looks hide their neighbours' faces and block light; the others let both through. */
    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return look(state).full() ? Shapes.block() : Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !look(state).full() && !state.getValue(WATERLOGGED);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos,
                                     BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    /** Whether there is water to stand in at {@code pos}. */
    protected static boolean inWater(BlockGetter level, BlockPos pos) {
        return level.getFluidState(pos).getType() == Fluids.WATER;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
