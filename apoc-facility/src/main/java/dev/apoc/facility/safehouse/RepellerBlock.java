package dev.apoc.facility.safehouse;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.lib.event.RepelEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Drives the infected off: with power ({@link SafehousePower}), every so often it sends out a pulse that those near it run
 * from for a few seconds ({@link RepelEvent}); then they come back. How far, how often and for how long: the config's
 * {@code [safehouse]}.
 */
public class RepellerBlock extends BaseEntityBlock implements SafehousePowered {
    public static final MapCodec<RepellerBlock> CODEC = simpleCodec(RepellerBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);
    /** Of how many the ring is that the client sees go out. */
    private static final int SPARKS = 64;

    public RepellerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(POWERED, SafehousePower.at(context.getLevel(), context.getClickedPos()));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return VoxelShapes.rotateHorizontal(SHAPE, state.getValue(FACING));
    }

    /** Vanilla would have mobs walk into anything that is not a full cube. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    public void power(ServerLevel level, BlockPos pos, BlockState state, boolean on) {
        if (state.getValue(POWERED) != on) level.setBlock(pos, state.setValue(POWERED, on), Block.UPDATE_CLIENTS);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Entity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, FacilityBlocks.INFECTED_REPELLER_ENTITY.get(), RepellerBlock::tick);
    }

    /** Its first pulse comes a second after the power does. */
    private static void tick(Level level, BlockPos pos, BlockState state, Entity entity) {
        ServerLevel server = (ServerLevel) level;
        if (level.getGameTime() % 20 == 0) ((RepellerBlock) state.getBlock()).power(server, pos, state, SafehousePower.at(level, pos));
        if (!state.getValue(POWERED)) {
            entity.next = 20;
            return;
        }
        if (--entity.next > 0) return;
        entity.next = FacilityConfig.repellerSeconds() * 20;
        RepelEvent.post(server, Vec3.atCenterOf(pos), FacilityConfig.repellerRadius(), FacilityConfig.repelledSeconds() * 20);
        level.playSound(null, pos, SafehouseSounds.REPEL.get(), SoundSource.BLOCKS, 1.5f, 1);
        level.blockEvent(pos, state.getBlock(), 0, 0);
    }

    /** The pulse, as the client sees it: a ring of sparks going out. */
    @Override
    protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
        if (!level.isClientSide) return true;
        for (int i = 0; i < SPARKS; i++) {
            double a = Math.PI * 2 * i / SPARKS, x = Math.cos(a), z = Math.sin(a);
            level.addParticle(ParticleTypes.END_ROD, pos.getX() + 0.5 + x * 0.6, pos.getY() + 1.1, pos.getZ() + 0.5 + z * 0.6, x * 0.55, 0, z * 0.55);
        }
        return true;
    }

    /** When it next sends out a pulse; not saved. */
    public static class Entity extends BlockEntity {
        private int next = 20;

        public Entity(BlockPos pos, BlockState state) {
            super(FacilityBlocks.INFECTED_REPELLER_ENTITY.get(), pos, state);
        }
    }
}
