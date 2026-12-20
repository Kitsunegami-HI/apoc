package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** Only the face towards the room gets a finish. The outside keeps its original plating. */
public final class CabinWallBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<CabinWallBlock> CODEC = simpleCodec(CabinWallBlock::new);
    public static final EnumProperty<Finish> FINISH = EnumProperty.create("finish", Finish.class);

    public enum Finish implements StringRepresentable {
        PLATE, FLOOR, OAK, RAIL, LINEN, SPROUT, CORNICE,
        SAGE, SAGE_RAIL, SAGE_LEAF, SAGE_CORNICE,
        TWILIGHT, TWILIGHT_RAIL, TWILIGHT_STAR, TWILIGHT_CORNICE,
        IVORY, MAPLE, STARS, PENDANT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public CabinWallBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FINISH, Finish.PLATE));
    }

    // The ceiling is a cosmetic cover for the skylight. Do not change the growing conditions below it.
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return switch (state.getValue(FINISH)) {
            case IVORY, MAPLE, STARS, PENDANT -> true;
            default -> false;
        };
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return propagatesSkylightDown(state, level, pos) ? 0 : super.getLightBlock(state, level, pos);
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        return switch (state.getValue(FINISH)) {
            case FLOOR, OAK -> SoundType.WOOD;
            default -> state.getSoundType();
        };
    }

    @Override
    protected MapCodec<CabinWallBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FINISH);
    }
}
