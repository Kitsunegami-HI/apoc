package dev.apoc.facility.crossing;

import dev.apoc.facility.kit.BigBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A level crossing's signal: dead, but that it rings now and then ({@link Crossings}). The cell with its lamps has all there
 * is to it, and shines while it rings, but by daylight; the lamps themselves the client draws over the dark ones, so its models know of none.
 */
public class CrossingSignalBlock extends BigBlock implements EntityBlock {
    /** What its lamps light round it: nothing, dead or by day; a little at dusk; most at night. */
    public static final IntegerProperty SHINE = IntegerProperty.create("shine", 0, 2);
    /** The cell with the lamps: the one on the post, one up. */
    public static final int LAMPS = 3;
    private static final int[] LIGHT = {0, 7, 11};

    public CrossingSignalBlock(String id, int width, int height, int depth, Properties properties) {
        super(id, width, height, depth, properties.lightLevel(state -> isLamps(state) ? LIGHT[state.getValue(SHINE)] : 0));
        registerDefaultState(defaultBlockState().setValue(SHINE, 0));
    }

    /** How much one that rings at {@code pos} is to shine: what throws red light on the road at night throws none that one would see by day. */
    static int shine(Level level, BlockPos pos) {
        int day = level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken();
        return day >= 13 ? 0 : day >= 8 ? 1 : 2;
    }

    public static boolean isLamps(BlockState state) {
        return state.getValue(((BigBlock) state.getBlock()).part()) == LAMPS;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isLamps(state) ? new CrossingSignalBlockEntity(pos, state) : null;
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != Crossings.SIGNAL.get() ? null : (l, pos, s, entity) -> ((CrossingSignalBlockEntity) entity).tick((ServerLevel) l);
    }

    /** Whoever writes blocks right into a chunk, as The Lost Cities does, leaves out what belongs to them: then it comes here, some time. */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return isLamps(state);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.getBlockEntity(pos);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SHINE);
    }
}
