package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.Seen;
import org.junit.jupiter.api.Test;

/** What a ping landed on, from the facts of it, and the order a ping on it gives (design doc: the command key). */
class PingKindTest {
    @Test
    void nothingIsTheSky() {
        assertEquals(PingKind.NOTHING, PingKind.of(Seen.nothing()));
    }

    @Test
    void blocksAreDoorsOrGround() {
        assertEquals(PingKind.DOOR, PingKind.of(Seen.block(true)));
        assertEquals(PingKind.GROUND, PingKind.of(Seen.block(false)));
    }

    @Test
    void entitiesByWhatTheyAre() {
        assertEquals(PingKind.ENEMY, PingKind.of(Seen.entity(true, false, false, false, false)));
        assertEquals(PingKind.DOWNED, PingKind.of(Seen.entity(false, true, false, false, false)));
        assertEquals(PingKind.MINE, PingKind.of(Seen.entity(false, false, true, false, false)));
        assertEquals(PingKind.FRIEND, PingKind.of(Seen.entity(false, false, false, true, false)));
        assertEquals(PingKind.ITEM, PingKind.of(Seen.entity(false, false, false, false, true)));
        // A thing that is none of these (a cow, a boat) marks the ground it stands on.
        assertEquals(PingKind.GROUND, PingKind.of(Seen.entity(false, false, false, false, false)));
    }

    @Test
    void anEnemyDownIsStillAnEnemy() {
        assertEquals(PingKind.ENEMY, PingKind.of(Seen.entity(true, true, false, false, false)));
    }

    @Test
    void oneOfOursDownIsToBeHelpedUpNotSelected() {
        assertEquals(PingKind.DOWNED, PingKind.of(Seen.entity(false, true, true, false, false)));
        assertEquals(PingKind.DOWNED, PingKind.of(Seen.entity(false, true, false, true, false)));
    }

    @Test
    void oneOfMineIsMineBeforeAFriend() {
        assertEquals(PingKind.MINE, PingKind.of(Seen.entity(false, false, true, true, false)));
    }

    @Test
    void anItemIsAnItem() {
        assertEquals(PingKind.ITEM, PingKind.of(Seen.entity(true, true, true, true, true)));
    }

    /** The lead's table: ground, go and hold; enemy, focus fire; door, stack; down, help up; nothing, follow. */
    @Test
    void whatAPingOrders() {
        assertEquals(OrderKind.MOVE_TO, PingKind.GROUND.defaultOrder());
        assertEquals(OrderKind.FOCUS_FIRE, PingKind.ENEMY.defaultOrder());
        assertEquals(OrderKind.STACK, PingKind.DOOR.defaultOrder());
        assertEquals(OrderKind.HELP_UP, PingKind.DOWNED.defaultOrder());
        assertEquals(OrderKind.FOLLOW, PingKind.NOTHING.defaultOrder());
        assertNull(PingKind.MINE.defaultOrder(), "selecting her is no order");
        assertNull(PingKind.FRIEND.defaultOrder());
        assertNull(PingKind.ITEM.defaultOrder());
    }

    /** A bed (an ordinary one or a surgery bed) is one to lie down in; a door is a door first. */
    @Test
    void aBedIsToLieDownIn() {
        assertEquals(PingKind.BED, PingKind.of(Seen.block(false, true)));
        assertEquals(PingKind.DOOR, PingKind.of(Seen.block(true, true)));
        assertEquals(dev.apoc.companion.squad.OrderKind.LIE_DOWN, PingKind.BED.defaultOrder());
    }
}
