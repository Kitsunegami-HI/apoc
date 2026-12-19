package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.brain.ArmourRepair;
import dev.apoc.companion.brain.Casualties;
import dev.apoc.companion.brain.Jams;
import org.junit.jupiter.api.Test;

/** How the squad brain weighs guns that jam ({@link Jams}; design doc: 卡壳). */
class JamsTest {
    /** What the job she is on counts more (the brain's {@code KEEP}). */
    private static final double KEEP = 0.3;
    /** A place, a point or a door, at the most (an order's 10, and 3 at most for how well she fits it). */
    private static final double PLACE = 13;

    /**
     * Covering one whose gun is jammed takes one off her place in a fight, a point or a door (even one on it), and never
     * off the cover of a casualty (the least wounded's, even one on this cover already and a gunner).
     */
    @Test
    void coverOverAPlaceUnderAnyCasualtysCover() {
        double light = Casualties.weight(false, false, 1F);
        assertTrue(Jams.COVER + Casualties.coverFit(false, 16) > PLACE + KEEP, "covering a jam weighs no more than a place: " + Jams.COVER);
        assertTrue(Jams.COVER + Casualties.coverFit(true, 0) + KEEP < Casualties.cover(light) + Casualties.coverFit(false, 16),
                "covering a jam weighs as much as the cover of the least wounded");
    }

    /**
     * Out of a fight, clearing her gun comes before her place, a point, a door and mending her armour (even while she is
     * at those), and after any casualty and its cover (one held brought round on one's own at its least, 16 blocks off,
     * half hurt), even while she is at it.
     */
    @Test
    void clearingAfterAnyCasualtyBeforeAPlaceOrMending() {
        double held = Casualties.HELD + Casualties.fit(false, Casualties.HELD_NEAR, 0.5), light = Casualties.weight(true, false, 1F);
        assertTrue(Jams.CLEAR > PLACE + KEEP && Jams.CLEAR > ArmourRepair.WEIGHT + KEEP, "clearing weighs no more than a place or mending: " + Jams.CLEAR);
        assertTrue(Jams.CLEAR + KEEP < held && Jams.CLEAR + KEEP < Casualties.cover(light), "clearing weighs as much as one held or a casualty's cover");
    }
}
