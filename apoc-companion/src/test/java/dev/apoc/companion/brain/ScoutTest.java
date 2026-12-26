package dev.apoc.companion.brain;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.character.Specialty;
import org.junit.jupiter.api.Test;

class ScoutTest {
    @Test
    void gettingHerOutIsDifferentFromTreatingHer() {
        double scout = Casualties.rescueFit(Specialty.SCOUT, true, 7, 0);
        assertTrue(scout > Casualties.rescueFit(Specialty.MEDIC, true, 7, 0));
        assertTrue(scout < Casualties.rescueFit(Specialty.MEDIC, true, 1, 0));
        assertTrue(Casualties.rescueFit(Specialty.SCOUT, false, 7, 0)
                < Casualties.rescueFit(Specialty.MEDIC, false, 7, 0));
        assertTrue(Casualties.rescueFit(Specialty.SCOUT, true, 7, 0.8)
                < Casualties.rescueFit(Specialty.ASSAULT, true, 7, 0));
    }
}
