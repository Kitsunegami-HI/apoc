package dev.apoc.facility.wild;

import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Named;
import dev.apoc.facility.kit.PropBlock;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A piece of a roof under snow that rises one for two along. It faces the way it climbs; a low piece and a high one make one
 * step of the roof. It keeps out the light from above, but behind a high piece daylight gets into the roof space: a room under
 * it needs a ceiling. (That side must not be made full: the game would no longer draw the wall behind it.)
 */
public class SnowSlopeBlock extends PropBlock {
    /** The piece: {@code edge} and {@code ridge} end at the top, half and whole; corners climb the way they face and to that side of it; a {@code gable} is closed at both its sides, to stand on the wall there. */
    public enum Slope implements Named {
        LOW, HIGH, LOW_EDGE, HIGH_EDGE, LOW_RIDGE, HIGH_RIDGE,
        LOW_OUTER_LEFT, LOW_OUTER_RIGHT, LOW_INNER_LEFT, LOW_INNER_RIGHT, HIGH_OUTER_LEFT, HIGH_OUTER_RIGHT, HIGH_INNER_LEFT, HIGH_INNER_RIGHT,
        LOW_GABLE, HIGH_GABLE, LOW_EDGE_GABLE, HIGH_EDGE_GABLE, LOW_RIDGE_GABLE, HIGH_RIDGE_GABLE;

        private Slope mirrored() {
            return valueOf(name().endsWith("_LEFT") ? name().replace("_LEFT", "_RIGHT") : name().replace("_RIGHT", "_LEFT"));
        }
    }

    public static final Look<Slope> SLOPE = Named.look("slope", Slope.LOW);

    public SnowSlopeBlock(String id, Properties properties) {
        super(id, false, SLOPE, properties);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState turned = super.mirror(state, mirror);
        return mirror == Mirror.NONE ? turned : turned.setValue(SLOPE.property(), state.getValue(SLOPE.property()).mirrored());
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }
}
