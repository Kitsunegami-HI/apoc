package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** One continuous pane per room. Only the outermost blocks carry a reveal, with a lamp at each corner. */
public final class CabinSkylightBlock extends TransparentBlock {
    public static final MapCodec<CabinSkylightBlock> CODEC = simpleCodec(CabinSkylightBlock::new);
    public static final EnumProperty<Frame> FRAME = EnumProperty.create("frame", Frame.class);

    public enum Frame implements StringRepresentable {
        GLASS, NORTH, EAST, SOUTH, WEST, NORTH_WEST, NORTH_EAST, SOUTH_EAST, SOUTH_WEST, PORT_NORTH, PORT_EAST, PORT_SOUTH, PORT_WEST;

        public boolean lamp() {
            return this == NORTH_WEST || this == NORTH_EAST || this == SOUTH_EAST || this == SOUTH_WEST;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public CabinSkylightBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FRAME, Frame.GLASS));
    }

    public BlockState pane(BlockPos pos, BoundingBox room) {
        boolean west = pos.getX() == room.minX(), east = pos.getX() == room.maxX();
        Frame frame;
        if (pos.getZ() == room.minZ()) frame = west ? Frame.NORTH_WEST : east ? Frame.NORTH_EAST : Frame.NORTH;
        else if (pos.getZ() == room.maxZ()) frame = west ? Frame.SOUTH_WEST : east ? Frame.SOUTH_EAST : Frame.SOUTH;
        else frame = west ? Frame.WEST : east ? Frame.EAST : Frame.GLASS;
        return defaultBlockState().setValue(FRAME, frame);
    }

    @Override
    public MapCodec<CabinSkylightBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FRAME);
    }
}
