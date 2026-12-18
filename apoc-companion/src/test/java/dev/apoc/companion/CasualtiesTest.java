package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.brain.Assign;
import dev.apoc.companion.brain.Casualties;
import org.junit.jupiter.api.Test;

/**
 * How the squad brain weighs its casualties ({@link Casualties}): who first, who does it, and the way one watched named
 * as her player has it.
 */
class CasualtiesTest {
    /** A player down first, then a companion down, then the worst wounds; any of them before a place in a fight or an order. */
    @Test
    void aPlayerDownFirstThenACompanionDownThenTheWorstWounds() {
        double player = Casualties.weight(true, true, 0), companion = Casualties.weight(false, true, 0);
        double worst = Casualties.weight(false, false, 0.1F), light = Casualties.weight(true, false, 0.9F);
        assertTrue(player > companion && companion > worst && worst > light, player + " " + companion + " " + worst + " " + light);
        assertTrue(light > 11 + 1, "light wounds weigh no more than a place in a fight: " + light);
        assertTrue(Casualties.cover(light) > 11 + 1, "covering a treatment weighs no more than a place in a fight");
    }

    /**
     * The rule for a medic over a nearer one who is not: she goes unless she is more than 8 blocks further off. Five blocks
     * further, the medic; twelve, the nearer one.
     */
    @Test
    void aMedicUnlessShesMoreThanEightBlocksFurther() {
        assertEquals(8, Casualties.MEDIC / Casualties.PER_BLOCK, 1e-9);
        assertTrue(Casualties.fit(true, 10, 0) > Casualties.fit(false, 5, 0), "five blocks further, the medic did not go");
        assertTrue(Casualties.fit(true, 17, 0) < Casualties.fit(false, 5, 0), "twelve blocks further, the medic went");
        assertTrue(Casualties.fit(false, 3, 0) > Casualties.fit(false, 6, 0), "of two who are not medics, not the nearer");
        assertTrue(Casualties.fit(false, 3, 0.5) < Casualties.fit(false, 3, 0), "her own wounds do not count against her");
    }

    /**
     * One job each and each to one: with a casualty who can treat herself and another who could treat her, she treats
     * herself and the other takes the cover; neither takes both.
     */
    @Test
    void sheTreatsHerselfAndTheOtherCovers() {
        double w = Casualties.weight(false, false, 0.5F);
        double fight = 11;
        // Jobs: her treatment, its cover, her place in the fight, the other's place in the fight.
        double[][] score = {
                {w + Casualties.SELF, Assign.CANNOT, fight, Assign.CANNOT},
                {w + Casualties.fit(false, 2, 0), Casualties.cover(w), Assign.CANNOT, fight},
        };
        int[] chosen = Assign.best(score, new int[] {-1, -1}, 0.3);
        assertEquals(0, chosen[0], "she did not treat herself");
        assertEquals(1, chosen[1], "the other did not cover her");
    }

    /** Her sector: ahead within 45°, to his right, behind, to his left. */
    @Test
    void theWayOneWatchedAsHerPlayerHasIt() {
        assertEquals(Casualties.Sector.FRONT, Casualties.sector(30, 0));
        assertEquals(Casualties.Sector.RIGHT, Casualties.sector(90, 0));
        assertEquals(Casualties.Sector.LEFT, Casualties.sector(-90, 0));
        assertEquals(Casualties.Sector.REAR, Casualties.sector(180, 0));
        assertEquals(Casualties.Sector.LEFT, Casualties.sector(100, 180));
        assertEquals(Casualties.Sector.RIGHT, Casualties.sector(-100, 180));
    }
}
