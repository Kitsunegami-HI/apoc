package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.brain.ArmourRepair;
import dev.apoc.companion.brain.Casualties;
import dev.apoc.companion.brain.Jams;
import dev.apoc.companion.brain.Sidearms;
import dev.apoc.companion.brain.TopOff;
import org.junit.jupiter.api.Test;

/** Her sidearm's rules ({@link Sidearms}; design doc: 副武器) and the top-off after a fight ({@link TopOff}; 打完补弹). */
class SidearmsTest {
    private static final double FAR = Double.POSITIVE_INFINITY;
    private static final long LONG_AGO = Long.MAX_VALUE / 2;
    /** What the job she is on counts more (the brain's {@code KEEP}). */
    private static final double KEEP = 0.3;
    /** A place, a point or a door, at the most (an order's 10, and 3 at most for how well she fits it). */
    private static final double PLACE = 13;

    /** Urgent: one of them within 8 blocks, one after her within 12, or a hit on her within 1.5 s; nothing else. */
    @Test
    void urgentIsCloseComingOrHit() {
        assertTrue(Sidearms.urgent(Sidearms.CLOSE, FAR, LONG_AGO), "one at 8 blocks is not urgent");
        assertFalse(Sidearms.urgent(Sidearms.CLOSE + 0.1, FAR, LONG_AGO), "one at 8.1 blocks is urgent");
        assertTrue(Sidearms.urgent(Sidearms.COMING, Sidearms.COMING, LONG_AGO), "one after her at 12 blocks is not urgent");
        assertFalse(Sidearms.urgent(Sidearms.COMING - 1, Sidearms.COMING + 0.1, LONG_AGO), "one after her at 12.1 blocks is urgent");
        assertTrue(Sidearms.urgent(FAR, FAR, Sidearms.HIT), "a hit 1.5 s ago is not urgent");
        assertFalse(Sidearms.urgent(FAR, FAR, Sidearms.HIT + 1), "a hit more than 1.5 s ago is urgent");
        assertFalse(Sidearms.urgent(FAR, FAR, LONG_AGO), "nothing at all is urgent");
        assertTrue(Sidearms.EASED > Sidearms.HIT, "the threat eases before a hit stops being urgent");
    }

    /**
     * Topping off after a fight comes before her place, a point, a door and mending her armour (even while she is at
     * those), after clearing a jam, and after any casualty and its cover (one held brought round on one's own at its
     * least, 16 blocks off, half hurt), even while she is at it.
     */
    @Test
    void toppingOffAfterAJamAndAnyCasualtyBeforeAPlaceOrMending() {
        double held = Casualties.HELD + Casualties.fit(false, Casualties.HELD_NEAR, 0.5), light = Casualties.weight(true, false, 1F);
        assertTrue(TopOff.WEIGHT > PLACE + KEEP && TopOff.WEIGHT > ArmourRepair.WEIGHT + KEEP, "topping off weighs no more than a place or mending: " + TopOff.WEIGHT);
        assertTrue(TopOff.WEIGHT + KEEP < Jams.CLEAR, "topping off weighs as much as clearing a jam");
        assertTrue(TopOff.WEIGHT + KEEP < held && TopOff.WEIGHT + KEEP < Casualties.cover(light), "topping off weighs as much as one held or a casualty's cover");
        assertTrue(TopOff.APART > 0, "all at the same moment");
    }
}
