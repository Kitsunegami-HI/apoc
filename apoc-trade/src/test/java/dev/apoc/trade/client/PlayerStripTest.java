package dev.apoc.trade.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Where the inventory, the rig and the backpack go in a trade screen, with the default skin's 18-pixel slots. */
class PlayerStripTest {
    private static PlayerStrip strip(int rig, int pack, int room) {
        return PlayerStrip.of(rig, pack, room, 18, 4 * 18 + 4, 4);
    }

    @Test
    void withNothingWornTheInventoryIsAlone() {
        assertEquals(new PlayerStrip(162, 76, false, 0, 0, 0, 0, 0, 0, 0, 0), strip(0, 0, 400));
    }

    @Test
    void withRoomAllThreeLieInARow() {
        // 162 + 4 + 72 + 4 + 162: a 420-wide panel's content.
        assertEquals(new PlayerStrip(404, 11 + 76, true, 166, 11, 4, 242, 11, 9, 0, 0), strip(12, 27, 404));
        assertEquals(new PlayerStrip(166 + 72, 11 + 76, true, 166, 11, 4, 242, 11, 0, 0, 0), strip(6, 0, 404));
        assertEquals(new PlayerStrip(166 + 162, 11 + 76, true, 166, 11, 0, 166, 11, 9, 0, 0), strip(0, 36, 404));
    }

    @Test
    void aLittleShortTheRigNarrows() {
        // A 427-wide window: 394 across. Twelve in rows of three are four rows, as high as a backpack of 36.
        PlayerStrip s = strip(12, 36, 394);
        assertFalse(s.column());
        assertEquals(3, s.rigColumns());
        assertEquals(224, s.packX());
        assertEquals(386, s.width());
        assertEquals(11 + 76, s.height());
    }

    @Test
    void tooNarrowTheyGoInAColumn() {
        // The narrowest window, 320 wide: 288 across, 122 beside the inventory, six slots.
        PlayerStrip s = strip(12, 27, 288);
        assertTrue(s.column());
        assertEquals(new PlayerStrip(162, 76, false, 0, 11, 4, 0, 11 + 3 * 18 + 4 + 11, 6, 6 * 18, 11 + 3 * 18 + 4 + 11 + 5 * 18), s);
        PlayerStrip pack = strip(0, 36, 288);
        assertEquals(new PlayerStrip(162, 76, false, 0, 11, 0, 0, 11, 6, 6 * 18, 11 + 6 * 18), pack);
        // A rig alone still fits beside the inventory.
        PlayerStrip rig = strip(8, 0, 288);
        assertFalse(rig.column());
        assertEquals(166 + 72, rig.width());
    }
}
