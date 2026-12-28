package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.Wheel;
import dev.apoc.companion.squad.WheelEntry;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What the order wheel offers for each target, where, and which sector a pointer is over. */
class WheelTest {
    @Test
    void gesturesAreOnlyForMyOwnCompanion() {
        var page = Arrays.asList(Wheel.company());
        for (var gesture : List.of(WheelEntry.PILLOW, WheelEntry.RUB, WheelEntry.CURL)) {
            assertTrue(page.contains(gesture));
            for (var target : PingKind.values()) assertEquals(target == PingKind.MINE, Wheel.offers(target, gesture));
        }
        var social = Arrays.asList(Wheel.social());
        for (var entry : List.of(WheelEntry.PAT, WheelEntry.HUG, WheelEntry.STROLL, WheelEntry.LEAN, WheelEntry.END_MOMENT,
                WheelEntry.EAR, WheelEntry.TAIL, WheelEntry.ANSWER, WheelEntry.CHEEK, WheelEntry.CUP, WheelEntry.NEST)) {
            assertTrue(social.contains(entry));
            assertFalse(offered(PingKind.MINE).contains(entry));
            for (var target : PingKind.values()) assertEquals(target == PingKind.MINE, Wheel.offers(target, entry));
        }
        for (var entry : ALWAYS) assertTrue(offered(PingKind.MINE).contains(entry));
        assertTrue(social.contains(WheelEntry.RETREAT));
    }

    private static final WheelEntry[] ALWAYS = {WheelEntry.FOLLOW, WheelEntry.HOLD_HERE, WheelEntry.REGROUP, WheelEntry.RETREAT,
            WheelEntry.FREE_FIRE, WheelEntry.ON_MY_LEAD, WheelEntry.HOLD_FIRE};

    private static List<WheelEntry> offered(PingKind kind) {
        return Arrays.stream(Wheel.slots(kind)).filter(e -> e != null).toList();
    }

    @Test
    void theOrdersAndRulesAreAlwaysThereInTheSamePlace() {
        for (PingKind kind : PingKind.values()) {
            WheelEntry[] s = Wheel.slots(kind);
            assertEquals(Wheel.SLOTS, s.length);
            assertArrayEquals(new WheelEntry[] {WheelEntry.FOLLOW, WheelEntry.HOLD_HERE, WheelEntry.REGROUP, WheelEntry.RETREAT},
                    Arrays.copyOfRange(s, 3, 7), kind + ": the orders moved");
            assertArrayEquals(new WheelEntry[] {WheelEntry.HOLD_FIRE, WheelEntry.ON_MY_LEAD, WheelEntry.FREE_FIRE},
                    Arrays.copyOfRange(s, 8, 11), kind + ": the rules moved");
            for (WheelEntry e : ALWAYS) assertTrue(Wheel.offers(kind, e), kind + " lacks " + e);
        }
    }

    @Test
    void aSupplyPodOffersOneTripOrJustAMark() {
        assertEquals(dev.apoc.companion.squad.OrderKind.RESUPPLY, PingKind.SUPPLY.defaultOrder());
        assertEquals(WheelEntry.RESUPPLY, Wheel.slots(PingKind.SUPPLY)[Wheel.MAIN]);
        assertTrue(Wheel.offers(PingKind.SUPPLY, WheelEntry.MARK));
        for (PingKind kind : PingKind.values()) assertEquals(kind == PingKind.SUPPLY, Wheel.offers(kind, WheelEntry.RESUPPLY));
    }

    @Test
    void markOnlyWheneverThereIsSomethingToMark() {
        for (PingKind kind : PingKind.values()) {
            assertEquals(kind != PingKind.NOTHING, Wheel.offers(kind, WheelEntry.MARK), kind.toString());
            if (kind != PingKind.NOTHING) assertEquals(WheelEntry.MARK, Wheel.slots(kind)[7]);
        }
    }

    @Test
    void groundOffersMovingThereAndAWallBlowingAWayIn() {
        assertEquals(WheelEntry.MOVE_THERE, Wheel.slots(PingKind.GROUND)[Wheel.MAIN]);
        assertEquals(ALWAYS.length + 4, offered(PingKind.GROUND).size());
        assertEquals(WheelEntry.MEAL, Wheel.slots(PingKind.GROUND)[Wheel.THIRD]);
        assertEquals(WheelEntry.DOWNTIME, Wheel.slots(PingKind.GROUND)[Wheel.FIFTH]);
        assertEquals(WheelEntry.WALL_CHARGE, Wheel.slots(PingKind.GROUND, true, false)[Wheel.SECOND]);
        assertEquals(WheelEntry.GO, Wheel.slots(PingKind.GROUND, true, true)[Wheel.SECOND], "once ordered to the wall, the word");
        assertTrue(Wheel.offers(PingKind.GROUND, WheelEntry.WALL_CHARGE));
        assertFalse(Wheel.offers(PingKind.ENEMY, WheelEntry.WALL_CHARGE));
    }

    @Test
    void anEnemyOffersFocusFireAndMarking() {
        assertEquals(WheelEntry.FOCUS_FIRE, Wheel.slots(PingKind.ENEMY)[Wheel.MAIN]);
        assertEquals(ALWAYS.length + 2, offered(PingKind.ENEMY).size());
        assertFalse(Wheel.offers(PingKind.ENEMY, WheelEntry.MOVE_THERE));
    }

    @Test
    void aDoorOffersStackingTheThreeWaysInHoldingAndOnceOrderedTheWord() {
        WheelEntry[] s = Wheel.slots(PingKind.DOOR);
        assertEquals(WheelEntry.STACK, s[Wheel.MAIN]);
        assertEquals(WheelEntry.FLASH_GO, s[Wheel.SECOND]);
        assertEquals(WheelEntry.OPEN_GO, s[Wheel.THIRD]);
        assertEquals(WheelEntry.CHARGE_GO, s[Wheel.FOURTH]);
        assertEquals(WheelEntry.HOLD_DOOR, s[Wheel.FIFTH]);
        assertEquals(WheelEntry.GO, Wheel.slots(PingKind.DOOR, false, true)[Wheel.MAIN], "ordered to it, the main sector is the word");
        for (WheelEntry e : new WheelEntry[] {WheelEntry.STACK, WheelEntry.OPEN_GO, WheelEntry.FLASH_GO, WheelEntry.CHARGE_GO, WheelEntry.HOLD_DOOR, WheelEntry.GO}) {
            assertTrue(Wheel.offers(PingKind.DOOR, e), e.toString());
            assertTrue(e.enabled());
        }
        assertFalse(Wheel.offers(PingKind.DOOR, WheelEntry.WALL_CHARGE), "a door is blown as a door");
        for (int slot = 0; slot < Wheel.SLOTS; slot++) assertEquals(slot <= 2 || slot >= 11, Wheel.context(slot), "the five at the top are about the target");
    }

    @Test
    void someoneDownOffersHelp() {
        assertEquals(WheelEntry.HELP_UP, Wheel.slots(PingKind.DOWNED)[Wheel.MAIN]);
        assertFalse(Wheel.offers(PingKind.DOWNED, WheelEntry.SELECT));
    }

    @Test
    void oneOfMineOffersSelectingAndOrdersForHerAlone() {
        WheelEntry[] s = Wheel.slots(PingKind.MINE);
        assertEquals(WheelEntry.SELECT, s[Wheel.MAIN]);
        assertEquals(WheelEntry.HER_FOLLOW, s[Wheel.SECOND]);
        assertEquals(WheelEntry.HER_HOLD, s[Wheel.THIRD]);
        assertFalse(Wheel.offers(PingKind.FRIEND, WheelEntry.SELECT), "another's companion is not to select");
    }

    @Test
    void theSkyOffersDowntimeAndFoodIsHandedOnlyToYourOwnCompanion() {
        assertEquals(ALWAYS.length + 2, offered(PingKind.NOTHING).size());
        assertEquals(WheelEntry.DOWNTIME, Wheel.slots(PingKind.NOTHING)[Wheel.MAIN]);
        assertEquals(WheelEntry.MEAL, Wheel.slots(PingKind.NOTHING)[Wheel.THIRD]);
        for (PingKind k : PingKind.values()) assertEquals(k == PingKind.MINE, Wheel.offers(k, WheelEntry.OFFER_FOOD));
        assertEquals(ALWAYS.length + 1, offered(PingKind.FRIEND).size());
        assertEquals(ALWAYS.length + 1, offered(PingKind.ITEM).size());
    }

    @Test
    void entriesThatSetARuleSayWhich() {
        assertEquals(Engagement.FREE_FIRE, WheelEntry.FREE_FIRE.engagement());
        assertEquals(Engagement.ON_MY_LEAD, WheelEntry.ON_MY_LEAD.engagement());
        assertEquals(Engagement.HOLD_FIRE, WheelEntry.HOLD_FIRE.engagement());
        assertNull(WheelEntry.FOLLOW.engagement());
    }

    @Test
    void thePointerPicksTheSectorItIsOver() {
        double dead = 20, r = 50;
        assertEquals(-1, Wheel.slotAt(0, 0, dead), "the middle");
        assertEquals(-1, Wheel.slotAt(10, -10, dead), "still the middle");
        assertEquals(0, Wheel.slotAt(0, -r, dead), "straight up");
        assertEquals(6, Wheel.slotAt(r * Math.sin(Wheel.angleOf(6)), -r * Math.cos(Wheel.angleOf(6)), dead), "retreat, at the bottom");
        for (int slot = 0; slot < Wheel.SLOTS; slot++) {
            double a = Wheel.angleOf(slot);
            assertEquals(slot, Wheel.slotAt(r * Math.sin(a), -r * Math.cos(a), dead), "the middle of sector " + slot);
            // Just inside either edge.
            double half = Math.PI / Wheel.SLOTS - 1e-3;
            assertEquals(slot, Wheel.slotAt(r * Math.sin(a + half), -r * Math.cos(a + half), dead), "sector " + slot + "'s clockwise edge");
            assertEquals(slot, Wheel.slotAt(r * Math.sin(a - half), -r * Math.cos(a - half), dead), "sector " + slot + "'s other edge");
        }
        // Right is clockwise from the top: the orders are on the right, the rules on the left.
        assertEquals(WheelEntry.FOLLOW, Wheel.slots(PingKind.GROUND)[Wheel.slotAt(r, 0, dead)]);
        assertEquals(WheelEntry.FREE_FIRE, Wheel.slots(PingKind.GROUND)[Wheel.slotAt(-r, 0, dead)]);
    }

    /** A bed offers lying down in it, and going there to hold. */
    @Test
    void aBedOffersLyingDownAndGoingThere() {
        WheelEntry[] s = Wheel.slots(PingKind.BED);
        assertEquals(WheelEntry.LIE_DOWN, s[Wheel.MAIN]);
        assertEquals(WheelEntry.MOVE_THERE, s[Wheel.SECOND]);
        assertEquals(ALWAYS.length + 3, offered(PingKind.BED).size());
        assertFalse(Wheel.offers(PingKind.GROUND, WheelEntry.LIE_DOWN), "lying down on the ground");
        assertFalse(Wheel.offers(PingKind.MINE, WheelEntry.LIE_DOWN), "lying down on a companion");
    }
}
