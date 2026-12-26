package dev.apoc.fx.client.kit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.IQuadTransformer;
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

    /** A picture 128 by 64 at (256, 192) of an atlas of 1024 by 512. */
    private static final class Picture extends TextureAtlasSprite implements AutoCloseable {
        Picture() {
            super(ResourceLocation.parse("test:atlas"), new SpriteContents(ResourceLocation.parse("test:sheet"), new FrameSize(128, 64),
                    new NativeImage(128, 64, true), ResourceMetadata.EMPTY), 1024, 512, 256, 192);
        }

        @Override
        public void close() {
            contents().close();
        }
    }

    private static BakedQuad face(Direction side, TextureAtlasSprite sprite, float[] from, float[] to) {
        int[] data = new int[4 * IQuadTransformer.STRIDE];
        for (int k = 0; k < 4; k++) {
            FaceInfo.VertexInfo corner = FaceInfo.fromFacing(side).getVertexInfo(k);
            float[] at = {corner.xFace == FaceInfo.Constants.MAX_X ? to[0] : from[0], corner.yFace == FaceInfo.Constants.MAX_Y ? to[1] : from[1],
                    corner.zFace == FaceInfo.Constants.MAX_Z ? to[2] : from[2]};
            for (int i = 0; i < 3; i++) data[k * IQuadTransformer.STRIDE + IQuadTransformer.POSITION + i] = Float.floatToRawIntBits(at[i]);
        }
        return new BakedQuad(data, -1, side, sprite, true);
    }

    /** What a face laid with this piece of a sheet of 4 by 2 shows, in the picture's pixels: from u, to u, from v, to v. */
    private static float[] shown(BakedQuad face, int piece) {
        int[] data = KitModel.lay(face, new KitGeometry.Sheet(4, 2, false), piece).getVertices();
        float[] out = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int k = 0; k < 4; k++) {
            float u = Float.intBitsToFloat(data[k * IQuadTransformer.STRIDE + IQuadTransformer.UV0]) * 1024 - 256;
            float v = Float.intBitsToFloat(data[k * IQuadTransformer.STRIDE + IQuadTransformer.UV0 + 1]) * 512 - 192;
            out[0] = Math.min(out[0], u);
            out[1] = Math.max(out[1], u);
            out[2] = Math.min(out[2], v);
            out[3] = Math.max(out[3], v);
        }
        return out;
    }

    /**
     * A face that lies all past the edge of the block, as the ends of a beam that stands out of a wall do, shows the last row
     * of pixels of its own piece: on the line itself it would show the next piece's, or what lies beside the sheet.
     */
    @Test
    void aFacePastTheEdgeShowsTheLastPixelsOfItsOwnPiece() {
        try (Picture sprite = new Picture()) {
            for (Direction side : Direction.values()) for (Direction.Axis axis : Direction.Axis.values()) {
                if (axis == side.getAxis()) continue;
                for (float[] past : new float[][] {{-0.025f, 0}, {1, 1.025f}, {-0.3f, -0.1f}, {1.1f, 1.3f}}) {
                    float[] from = {0.25f, 0.25f, 0.25f}, to = {0.75f, 0.75f, 0.75f};
                    from[axis.ordinal()] = past[0];
                    to[axis.ordinal()] = past[1];
                    for (int piece = 0; piece < 8; piece++) {
                        float[] shows = shown(face(side, sprite, from, to), piece);
                        int left = piece % 4 * 32, top = piece / 4 * 32;
                        String what = side + " past " + axis + " " + past[0] + ", piece " + piece + ": " + Arrays.toString(shows);
                        assertTrue(shows[0] >= left + 0.49f && shows[1] <= left + 31.51f && shows[2] >= top + 0.49f && shows[3] <= top + 31.51f, what);
                        assertTrue(shows[1] - shows[0] < 0.01f ^ shows[3] - shows[2] < 0.01f, what);
                    }
                }
            }
        }
    }

    /** Any other face shows what lies where it is, right up to the edge; one partly past the edge, what is left of it. */
    @Test
    void aFaceWithinTheBlockShowsWhatLiesWhereItIs() {
        try (Picture sprite = new Picture()) {
            float slack = 32 * sprite.uvShrinkRatio() + 1e-3f;
            assertArrayEquals(new float[] {64, 96, 32, 64}, shown(face(Direction.SOUTH, sprite, new float[] {0, 0, 0}, new float[] {1, 1, 1}), 6), slack);
            assertArrayEquals(new float[] {8, 16, 16, 24}, shown(face(Direction.SOUTH, sprite, new float[] {0.25f, 0.25f, 0}, new float[] {0.5f, 0.5f, 1}), 0), slack);
            assertArrayEquals(new float[] {0, 8, 0, 32}, shown(face(Direction.UP, sprite, new float[] {-0.1f, 0, 0}, new float[] {0.25f, 1, 1.2f}), 0), slack);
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
