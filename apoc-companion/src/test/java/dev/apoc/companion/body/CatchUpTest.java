package dev.apoc.companion.body;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CatchUpTest {
    @Test
    void extraSpeedIsGradualAndBoundedEvenAfterASuddenMove() {
        double sprint = Body.SPRINTING;
        assertEquals(sprint * 1.05, CatchUp.pace(0, 4), 1e-8);
        assertEquals(sprint * 1.10, CatchUp.pace(sprint, 6), 1e-8);
        assertEquals(sprint * 1.15, CatchUp.pace(sprint, 8), 1e-8);
        assertEquals(sprint * 1.30, CatchUp.pace(sprint, 16), 1e-8);
        assertEquals(Body.SPRINT_JUMPING * 1.30, CatchUp.pace(20, 90), 1e-8);
    }
}
