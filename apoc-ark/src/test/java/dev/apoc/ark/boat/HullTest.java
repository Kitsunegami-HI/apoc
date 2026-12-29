package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HullTest {
    @Test
    void onlyAnEmptyTankOrALostBoatShowsZero() {
        assertEquals(0, Hull.percent(0, 200));
        assertEquals(1, Hull.percent(0.001, 200));
        assertEquals(82, Hull.percent(163, 200));
        assertEquals(100, Hull.percent(199.9, 200));
        assertEquals(1, Hull.percent(1, Hull.tank(240)));
    }

    @Test
    void slowsAtEachThirdBeforeRounding() {
        float third = Hull.WHOLE / 3;
        assertEquals(1, Hull.pace(Math.nextUp(2 * third)));
        assertEquals(0.8, Hull.pace(2 * third));
        assertEquals(0.8, Hull.pace(Math.nextUp(third)));
        assertEquals(0.5, Hull.pace(third));
    }

    @Test
    void aBlastReachesTwiceItsRadius() {
        assertEquals(57, Hull.blast(0, 4, 1));
        assertEquals(22, Hull.blast(4, 4, 1));
        assertEquals(1, Hull.blast(8, 4, 1));
        assertEquals(0, Hull.blast(8.001, 4, 1));
        assertEquals(0, Hull.blast(0, 0, 1));
        assertEquals(22, Hull.blast(0, 4, 0.5));
        assertEquals(0, Hull.blast(0, 4, 0));
    }

    @Test
    void aKnockCostsTheSquareOfHerPaceFromFourBlocksASecond() {
        assertEquals(0, Hull.knock(-Helm.ASTERN));
        assertEquals(0, Hull.knock(Math.nextDown(0.2)));
        assertEquals(7.5, Hull.knock(0.2));
        assertEquals(30, Hull.knock(Helm.AHEAD));
    }

    @Test
    void sinksFasterUntilSheMakesEightHundredthsATick() {
        assertEquals(0, Hull.descent(0));
        assertEquals(0.04, Hull.descent(20));
        assertEquals(0.08, Hull.descent(40));
        assertEquals(0.08, Hull.descent(299));
    }

    @Test
    void fourCanistersInWholeItemsAndFourTimesAsLongIdling() {
        int tank = Hull.tank(10);
        assertEquals(4, Hull.fits(0, tank, 1));
        assertEquals(1, Hull.fits(1, tank, 2));
        assertEquals(0, Hull.fits(tank / 4 + 1, tank, 3));
        assertEquals(0, Hull.fits(0, tank, Integer.MAX_VALUE));
        int running = tank / 4, idle = running;
        for (int i = 0; i < 10 * 60 * 20; i++) {
            running = Hull.burn(running, true);
            idle = Hull.burn(idle, false);
        }
        assertEquals(0, running);
        assertEquals(3 * tank / 16, idle);
        assertEquals(0, Hull.burn(1, true));
    }
}
