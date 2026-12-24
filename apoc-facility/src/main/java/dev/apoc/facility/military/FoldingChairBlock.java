package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** A folding chair. Whose it is it says on its back, if it is a village hall's. */
public final class FoldingChairBlock extends HorizontalPropBlock {
    /** {@code NONE}: any chair. {@code HALL}: the village hall's, all of one make, 公民館 on their backs. {@code GROWN}: one of those, and a bush has come up through it. */
    public enum Mark implements StringRepresentable {
        NONE, HALL, GROWN;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Mark> MARK = EnumProperty.create("mark", Mark.class);

    public FoldingChairBlock(Properties properties) {
        super(ShapePreset.CHAIR, properties);
        registerDefaultState(defaultBlockState().setValue(MARK, Mark.NONE));
    }

    /** Nothing makes these from data; this only says what they are. */
    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(MARK);
    }
}
