package dev.apoc.medical.drug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The rhythm of the drug use motions (#132): the same beats over any length of use. */
class DrugMotionTest {
    private static final float EPS = 1e-4f;

    /**
     * The ticks of a whole use at which a beat sounds, counted as ticks used once that tick is done; asked as
     * {@code DrugItem#onUseTick} asks, which is given the ticks left before the tick.
     */
    private static List<Integer> soundTicks(Drug.Animation animation, int duration) {
        List<Integer> ticks = new ArrayList<>();
        for (int remaining = duration; remaining > 0; remaining--) {
            if (DrugMotion.soundsNow(animation, duration, remaining - 1)) ticks.add(duration - remaining + 1);
        }
        return ticks;
    }

    @Test
    void progressRunsFromStartToEndAndStaysThere() {
        assertEquals(0, DrugMotion.progress(60, 60, 0), EPS);
        assertEquals(0.5f, DrugMotion.progress(60, 30, 0), EPS);
        assertEquals(0.5f + 0.5f / 60, DrugMotion.progress(60, 30, 0.5f), EPS);
        assertEquals(1, DrugMotion.progress(60, -5, 0), EPS);
        assertEquals(1, DrugMotion.progress(0, 0, 0), EPS);
    }

    @Test
    void eachBeatSoundsOnceHalfWayThrough() {
        // A bandage: 60 ticks, three loops; each sounds half way round, at ticks 10, 30 and 50.
        assertEquals(List.of(10, 30, 50), soundTicks(Drug.Animation.WRAP, 60));
        assertEquals(2, soundTicks(Drug.Animation.TIGHTEN, 40).size());
        assertEquals(List.of(18), soundTicks(Drug.Animation.PILL, 40));
    }

    @Test
    void aSlowerUseHasTheSameBeatsSpreadOut() {
        // Downed, the same bandage takes 1.5 times as long: still three sounds, later.
        assertEquals(List.of(15, 45, 75), soundTicks(Drug.Animation.WRAP, 90));
        assertEquals(DrugMotion.phase(Drug.Animation.SPLINT, 0.25f), DrugMotion.phase(Drug.Animation.SPLINT, DrugMotion.progress(90, 90 - 22, 0.5f)), EPS);
    }

    @Test
    void vanillaMotionsHaveNoneOfTheirOwn() {
        for (Drug.Animation a : List.of(Drug.Animation.NONE, Drug.Animation.EAT, Drug.Animation.DRINK)) {
            assertFalse(a.custom());
            assertTrue(soundTicks(a, 60).isEmpty());
        }
        assertTrue(Drug.Animation.WRAP.twoHanded() && Drug.Animation.KIT.twoHanded());
        assertFalse(Drug.Animation.PILL.twoHanded());
    }

    @Test
    void aPulseGoesOutAndBackEachBeat() {
        // Splint: three presses over the use; each press is deepest half way through its beat.
        assertEquals(0, DrugMotion.pulse(Drug.Animation.SPLINT, 0), EPS);
        assertEquals(1, DrugMotion.pulse(Drug.Animation.SPLINT, 1 / 6f), EPS);
        assertEquals(0, DrugMotion.pulse(Drug.Animation.SPLINT, 1 / 3f), 1e-3f);
        assertEquals(0, DrugMotion.ease(-1, 0, 0.4f), EPS);
        assertEquals(1, DrugMotion.ease(0.5f, 0, 0.4f), EPS);
    }
}
