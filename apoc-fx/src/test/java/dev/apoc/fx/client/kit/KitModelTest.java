package dev.apoc.fx.client.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.Direction;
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
}
