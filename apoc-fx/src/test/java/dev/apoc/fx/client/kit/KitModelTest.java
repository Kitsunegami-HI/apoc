package dev.apoc.fx.client.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class KitModelTest {
    /** Going to the right along a wall, seen from outside, the sheet goes on to its next column; going down, to its next row. */
    @Test
    void theSheetReadsOnAlongEverySide() {
        for (Direction side : Direction.values()) {
            Direction right = switch (side) {
                case NORTH -> Direction.WEST;
                case SOUTH, UP, DOWN -> Direction.EAST;
                case WEST -> Direction.SOUTH;
                case EAST -> Direction.NORTH;
            };
            Direction down = switch (side) {
                case UP -> Direction.SOUTH;
                case DOWN -> Direction.NORTH;
                default -> Direction.DOWN;
            };
            for (int k = -9; k < 9; k++) {
                int here = KitModel.tile(side, k, k * 2, 5 - k, 4, 3);
                int next = KitModel.tile(side, k + right.getStepX(), k * 2, 5 - k + right.getStepZ(), 4, 3);
                int below = KitModel.tile(side, k, k * 2 + down.getStepY(), 5 - k + down.getStepZ(), 4, 3);
                assertEquals((here % 4 + 1) % 4 + here / 4 * 4, next, side + " to the right");
                assertEquals(here % 4 + (here / 4 + 1) % 3 * 4, below, side + " down");
            }
        }
    }

    @Test
    void aNeighbourCountsOnTheSideItIsSeen() {
        int east = 1 << Direction.EAST.get3DDataValue(), up = 1 << Direction.UP.get3DDataValue(), north = 1 << Direction.NORTH.get3DDataValue();
        assertEquals(2, KitModel.joined(Direction.SOUTH, east));
        assertEquals(8, KitModel.joined(Direction.NORTH, east));
        assertEquals(1, KitModel.joined(Direction.WEST, up));
        assertEquals(1, KitModel.joined(Direction.UP, north));
        assertEquals(4, KitModel.joined(Direction.DOWN, north));
        assertEquals(2, KitModel.joined(Direction.EAST, north));
        assertEquals(11, KitModel.joined(Direction.UP, north | east | 1 << Direction.WEST.get3DDataValue()));
    }

    private static KitGeometry.When when(String json) {
        return KitGeometry.When.read(JsonParser.parseString(json).getAsJsonObject());
    }

    private static int bit(Direction d) {
        return 1 << d.get3DDataValue();
    }

    @Test
    void aPartShowsByItsNeighboursAndItsPlaceInTheRow() {
        KitGeometry.When end = when("{\"when\": {\"west\": false}}"), post = when("{\"when\": {\"west\": true, \"east\": true}, \"every\": [\"x\", 3]}");
        assertTrue(end.shows(bit(Direction.EAST), 4, 0, 0));
        assertFalse(end.shows(bit(Direction.WEST), 4, 0, 0));
        int both = bit(Direction.EAST) | bit(Direction.WEST);
        for (int x = -9; x < 9; x++) assertEquals(Math.floorMod(x, 3) == 0, post.shows(both, x, 0, 0), "at " + x);
        assertFalse(post.shows(bit(Direction.EAST), 0, 0, 0));
    }

    @Test
    void itsSidesTurnWithTheModel() {
        // Facing east is the model turned by 90 degrees: what was its west side is now to the north, its x runs along z.
        KitGeometry.When end = when("{\"when\": {\"west\": false}, \"every\": [\"x\", 2]}").turned(BlockModelRotation.X0_Y90);
        assertFalse(end.shows(bit(Direction.NORTH), 0, 0, 0));
        assertTrue(end.shows(bit(Direction.WEST), 1, 0, 0));
        assertFalse(end.shows(bit(Direction.WEST), 0, 0, 1));
    }

    @Test
    void anOffsetCountsFromEitherEnd() {
        assertTrue(when("{\"every\": [\"x\", 3, 3]}").shows(0, 0, 0, 0));
        assertTrue(when("{\"every\": [\"x\", 3, -1]}").shows(0, 2, 0, 0));
    }

    /** A wall that goes on only with blocks as high as itself ends where the next one is lower; of a property it does not have nothing is asked. */
    @Test
    void aNeighbourOfAnotherHeightIsNotTheSameBlockGoingOn() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BlockState low = Blocks.SNOW.defaultBlockState(), high = low.setValue(SnowLayerBlock.LAYERS, 3);
        assertFalse(KitModel.alike(low, high, List.of("layers")));
        assertTrue(KitModel.alike(high, high, List.of("layers")));
        assertTrue(KitModel.alike(low, high, List.of()));
        assertTrue(KitModel.alike(low, high, List.of("facing")));
        assertEquals(List.of("layers"), KitGeometry.read(JsonParser.parseString("""
                {"alike": ["layers"], "quads": [{"texture": "#a", "points": [[0,0,0,0,0], [0,1,0,0,1], [1,1,0,1,1], [1,0,0,1,0]]}]}""").getAsJsonObject(), null).alike());
    }

    /** What the game asks an item's model to draw must be the kit model: the one inside it lays no sheet and has no parts. */
    @Test
    void anItemIsDrawnFromTheKitModelItself() {
        Map<Direction, List<BakedQuad>> none = new EnumMap<>(Direction.class);
        for (Direction side : Direction.values()) none.put(side, List.of());
        KitModel model = new KitModel(new SimpleBakedModel(List.of(), none, true, true, true, null, ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY),
                Map.of(), List.of(), List.of());
        assertSame(model, model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false));
        assertEquals(List.of(model), model.getRenderPasses(null, false));
    }

    /** A face with corners given in any order begins where the game's own face of that side does. */
    @Test
    void aFreeFaceBeginsWhereTheGamesOwnDoes() {
        for (Direction side : Direction.values()) {
            Vector3f[] own = new Vector3f[4];
            for (int k = 0; k < 4; k++) {
                FaceInfo.VertexInfo corner = FaceInfo.fromFacing(side).getVertexInfo(k);
                own[k] = new Vector3f(corner.xFace == FaceInfo.Constants.MAX_X ? 0.9f : 0.2f, corner.yFace == FaceInfo.Constants.MAX_Y ? 0.7f : 0.1f,
                        corner.zFace == FaceInfo.Constants.MAX_Z ? 0.8f : 0.3f);
            }
            for (int by = 0; by < 4; by++) {
                Vector3f[] given = new Vector3f[4];
                for (int k = 0; k < 4; k++) given[k] = own[k + by & 3];
                assertEquals(own[0], given[KitGeometry.first(given, side)], side + " given from corner " + by);
            }
        }
    }

    /** Two like facets of a beam turned another way are lit the same: neither goes by the last bit of a number. */
    @Test
    void aFacetAtHalfARightAngleIsLitAsWhatItFacesUpOrDown() {
        float half = (float) Math.sqrt(0.5);
        for (float by : new float[] {-1e-6f, 0, 1e-6f}) {
            assertEquals(Direction.DOWN, KitGeometry.facing(new Vector3f(half + by, -half, 0)));
            assertEquals(Direction.UP, KitGeometry.facing(new Vector3f(0, half, half + by)));
            assertEquals(Direction.NORTH, KitGeometry.facing(new Vector3f(half + by, 0, -half)));
        }
    }
}
