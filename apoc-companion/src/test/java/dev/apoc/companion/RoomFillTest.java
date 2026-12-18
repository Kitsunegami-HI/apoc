package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.room.Cells;
import dev.apoc.companion.room.Room;
import dev.apoc.companion.room.RoomFill;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * Finding the room behind a door ({@link RoomFill}): the floor of a room and nothing past its walls; another door and a
 * narrow gap noted as openings and not gone through, a wide one gone through; a corridor followed; cover noted; a step
 * gone up; the door it came in by never gone back through, even blown away; past the cap a hall; spread over calls, the
 * same room; where the squad goes in to (the corners along the door's wall, straight ahead off the door's line).
 */
class RoomFillTest {
    /**
     * A plan of the feet level, row by row from north (z 0) to south, column by column from west (x 0): {@code #} a wall
     * (three high), {@code .} floor, {@code D} a door (two high), {@code _} a block one high, {@code s} a slab step with a
     * raised floor beyond it ({@code ^}, the floor a block up), {@code o} a hole (no floor). Round the plan, open ground.
     */
    private record Grid(String... rows) implements Cells {

        char at(int x, int z) {
            if (z < 0 || z >= rows.length || x < 0 || x >= rows[z].length()) return '.';
            return rows[z].charAt(x);
        }

        @Override
        public Kind at(int x, int y, int z) {
            char c = at(x, z);
            if (y <= 0) return c == 'o' && y == 0 ? Kind.OPEN : Kind.SOLID;
            if (y > 4) return Kind.OPEN;
            return switch (c) {
                case '#' -> y <= 3 ? Kind.SOLID : Kind.OPEN;
                case 'D' -> y <= 2 ? Kind.DOOR : Kind.OPEN;
                case '_' -> y == 1 ? Kind.SOLID : Kind.OPEN;
                case 's' -> y == 1 ? Kind.STEP : Kind.OPEN;
                case '^' -> y == 1 ? Kind.SOLID : Kind.OPEN;
                default -> Kind.OPEN;
            };
        }
    }

    /** The door in the north wall at x 3, the squad north of it. */
    private static final BlockPos DOOR = new BlockPos(3, 1, 0);

    private static Room fill(Grid g) {
        return new RoomFill(g, DOOR, Direction.NORTH).run();
    }

    @Test
    void aRoomIsItsFloorAndNothingPastItsWalls() {
        Room r = fill(new Grid(
                "###D###",
                "#.....#",
                "#.....#",
                "#.....#",
                "#######"));
        assertEquals(15, r.size());
        assertFalse(r.hall());
        assertTrue(r.openings().isEmpty(), "openings: " + r.openings());
        assertTrue(r.contains(new BlockPos(1, 1, 1)) && r.contains(new BlockPos(5, 1, 3)));
        assertFalse(r.contains(new BlockPos(3, 1, -1)), "the fill went back out of the door");
        assertEquals(new BlockPos(3, 1, 1), r.seed());
    }

    @Test
    void anotherDoorAndANarrowGapAreOpeningsAndAWideOneIsGoneThrough() {
        Room r = fill(new Grid(
                "###D###",
                "#.....#",
                "D.....#",
                "#.....#",
                "###.###",
                "#.....#",
                "#######"));
        assertEquals(15, r.size(), "it went through the gap");
        assertEquals(2, r.openings().size(), "openings: " + r.openings());
        assertTrue(r.openings().stream().anyMatch(o -> o.door() && o.pos().equals(new BlockPos(0, 1, 2)) && o.way() == Direction.WEST));
        assertTrue(r.openings().stream().anyMatch(o -> !o.door() && o.pos().equals(new BlockPos(3, 1, 4)) && o.way() == Direction.SOUTH));

        Room wide = fill(new Grid(
                "###D###",
                "#.....#",
                "#.....#",
                "###..##",
                "#.....#",
                "#.....#",
                "#######"));
        assertEquals(5 + 5 + 2 + 10, wide.size(), "a gap two wide is no opening: the room goes on through it");
        assertTrue(wide.openings().isEmpty());
    }

    @Test
    void aCorridorIsFollowedNotTakenForAGap() {
        Room r = fill(new Grid(
                "###D###",
                "###.###",
                "###.###",
                "###.###",
                "#.....#",
                "#.....#",
                "#######"));
        assertEquals(3 + 10, r.size(), "the corridor and the room at its end");
        assertTrue(r.openings().isEmpty(), "openings: " + r.openings());
    }

    @Test
    void coverIsNotedAStepGoneUpAndAHoleNotFloor() {
        Room r = fill(new Grid(
                "###D###",
                "#.....#",
                "#._.#.#",
                "#.....#",
                "#ss^^.#",
                "#######"));
        assertTrue(r.cover().contains(new BlockPos(2, 1, 2)), "a block one high is cover: " + r.cover());
        assertTrue(r.cover().contains(new BlockPos(4, 1, 2)), "a pillar is cover: " + r.cover());
        assertTrue(r.contains(new BlockPos(1, 2, 4)), "up onto the slab");
        assertTrue(r.contains(new BlockPos(3, 2, 4)), "and on along the raised floor");

        Room holed = fill(new Grid(
                "###D###",
                "#...o.#",
                "#######"));
        assertFalse(holed.contains(new BlockPos(4, 1, 1)), "no floor, no room");
        assertTrue(holed.contains(new BlockPos(4, 0, 1)), "down into the hole");
    }

    @Test
    void theDoorItCameInByIsNeverGoneBackThroughBlownAway() {
        Grid blown = new Grid(
                "###.###",
                "#.....#",
                "#.....#",
                "#######");
        Room r = new RoomFill(blown, DOOR, Direction.NORTH).run();
        assertEquals(10, r.size());
        Room narrow = new RoomFill(new Grid(
                "###.###",
                "#.....#",
                "#######"), DOOR, Direction.NORTH).run();
        assertEquals(5, narrow.size(), "one deep, the blown door is wall to it as the door was");
        assertFalse(r.hall());
    }

    @Test
    void pastTheCapItIsAHall() {
        String[] rows = new String[60];
        rows[0] = "#".repeat(30) + "D" + "#".repeat(29);
        for (int z = 1; z < 60; z++) rows[z] = "#" + ".".repeat(58) + "#";
        Grid big = new Grid(rows);
        Room r = new RoomFill(big, new BlockPos(30, 1, 0), Direction.NORTH).run();
        assertTrue(r.hall());
        assertEquals(RoomFill.CAP, r.size());
        assertEquals(new BlockPos(30 + Room.HALL_ALONG, 1, 1), r.corner(1),
                "in a hall a corner is only so far along");
    }

    @Test
    void spreadOverCallsItIsTheSameRoom() {
        Grid g = new Grid(
                "###D###",
                "#.....#",
                "D.....#",
                "#._...#",
                "#######");
        Room whole = fill(g);
        RoomFill bit = new RoomFill(g, DOOR, Direction.NORTH);
        int calls = 0;
        while (!bit.step(2)) calls++;
        Room bits = bit.result();
        assertTrue(calls >= 5, "not spread: " + calls);
        assertEquals(whole.cells(), bits.cells());
        assertEquals(whole.openings(), bits.openings());
        assertEquals(whole.cover(), bits.cover());
    }

    @Test
    void theCornersAlongTheDoorsWallAndStraightAhead() {
        Room r = fill(new Grid(
                "###D###",
                "#.....#",
                "#.....#",
                "#.....#",
                "#.....#",
                "#######"));
        // Going in (south), the clockwise of north is east: side +1 is east, -1 west.
        assertEquals(Direction.EAST, r.along(1));
        assertEquals(new BlockPos(5, 1, 1), r.corner(1));
        assertEquals(new BlockPos(1, 1, 1), r.corner(-1));
        BlockPos ahead = r.ahead(1);
        assertEquals(new BlockPos(4, 1, 3), ahead, "two in (half of four deep), one off the door's line");
        assertEquals(new BlockPos(2, 1, 1), r.byDoor(-1));

        Room inTheCorner = fill(new Grid(
                "###D#",
                "###.#",
                "#...#",
                "#####"));
        assertNull(inTheCorner.corner(1), "the room does not go east along the door's wall");
        assertNull(inTheCorner.corner(-1), "nor west: the door opens on a passage");
        assertNotNull(inTheCorner.ahead(1));
    }

    @Test
    void openingsAreTheWayOutOfTheRoom() {
        Room r = fill(new Grid(
                "###D###",
                "#.....#",
                "#.....D",
                "#######"));
        List<Room.Opening> o = r.openings();
        assertEquals(1, o.size());
        assertEquals(Direction.EAST, o.getFirst().way());
    }
}
