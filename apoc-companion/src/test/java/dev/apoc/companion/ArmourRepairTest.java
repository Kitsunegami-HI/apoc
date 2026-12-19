package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.brain.ArmourRepair;
import dev.apoc.companion.brain.Casualties;
import org.junit.jupiter.api.Test;

/** How the squad brain weighs a companion mending her own armour ({@link ArmourRepair}; design doc: 修护甲). */
class ArmourRepairTest {
    /** What the job she is on counts more (the brain's {@code KEEP}). */
    private static final double KEEP = 0.3;

    /**
     * Mending her armour comes after every casualty and its cover (one held brought round on one's own, at its least: 16
     * blocks off, half hurt), even while she is at it; and before her place, a point or a door (13 at most), even while
     * she is at that.
     */
    @Test
    void afterAnyCasualtyBeforeAPlace() {
        double held = Casualties.HELD + Casualties.fit(false, Casualties.HELD_NEAR, 0.5), light = Casualties.weight(true, false, 1F);
        assertTrue(ArmourRepair.WEIGHT + KEEP < held, "mending weighs as much as one held: " + ArmourRepair.WEIGHT + " against " + held);
        assertTrue(ArmourRepair.WEIGHT + KEEP < Casualties.cover(light), "mending weighs as much as the cover of the least wounded");
        assertTrue(ArmourRepair.WEIGHT > 13 + KEEP, "mending weighs no more than a place, a point or a door: " + ArmourRepair.WEIGHT);
    }
}
