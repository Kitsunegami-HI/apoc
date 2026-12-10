package dev.apoc.raid.disaster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.event.DisasterEvent.Phase;
import dev.apoc.lib.region.RegionPos;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class StormTest {
    private static final long MIN = DisasterKind.TICKS_PER_MINUTE;
    private static final int SIZE = 512;
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace("overworld"));
    private static final RegionPos EYE = new RegionPos(4, -3);

    /** The ash storm's defaults: warning 3, eye active 15, spread 2, ramp 1, easing 4, reach 1; full strength everywhere. */
    private static Storm storm() {
        return storm(1);
    }

    private static Storm storm(float strength) {
        Long2FloatOpenHashMap strengths = new Long2FloatOpenHashMap();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) strengths.put(EYE.offset(dx, dz).asLong(), strength);
        return new Storm(Disasters.ASH_STORM, OVERWORLD, EYE, 1, 0, 3 * MIN, 15 * MIN, 2 * MIN, MIN, 4 * MIN, strengths, 90, 1);
    }

    @Test
    void theWholeGoesThroughItsStagesInOrder() {
        Storm s = storm();
        assertEquals(Storm.Stage.WARNING, s.stage(0));
        assertEquals(Storm.Stage.WARNING, s.stage(3 * MIN - 1));
        assertEquals(Storm.Stage.ACTIVE, s.stage(3 * MIN), "the eye's arrival is the whole's active phase");
        // The outer ring begins clearing 2 minutes before the eye would: easing from 3 + 15 - 2 = 16 minutes.
        assertEquals(Storm.Stage.ACTIVE, s.stage(16 * MIN - 1));
        assertEquals(Storm.Stage.EASING, s.stage(16 * MIN));
        // The eye clears last: 3 + 15 + 4 = 22 minutes.
        assertEquals(Storm.Stage.EASING, s.stage(22 * MIN - 1));
        assertEquals(Storm.Stage.OVER, s.stage(22 * MIN));
        assertEquals(22 * MIN, s.end());
    }

    @Test
    void itSpreadsFromTheEyeAndDrawsBack() {
        Storm s = storm();
        RegionPos ring1 = EYE.offset(1, -1);
        assertEquals(0, s.ring(EYE));
        assertEquals(1, s.ring(ring1));
        assertFalse(s.covers(EYE.offset(2, 0)), "two rings out is outside a reach of 1");
        // The first ring is reached 2 minutes after the eye, and begins clearing 2 minutes before it.
        assertEquals(3 * MIN, s.arrival(0));
        assertEquals(5 * MIN, s.arrival(1));
        assertEquals(18 * MIN, s.easeStart(0));
        assertEquals(16 * MIN, s.easeStart(1));
        assertEquals(Optional.of(Phase.WARNING), s.phase(1, 4 * MIN), "the first ring waits while the eye has it");
        assertEquals(Optional.of(Phase.ACTIVE), s.phase(0, 4 * MIN));
        assertEquals(Optional.of(Phase.ACTIVE), s.phase(1, 5 * MIN));
        assertEquals(Optional.of(Phase.EASING), s.phase(1, 17 * MIN));
        assertEquals(Optional.of(Phase.ACTIVE), s.phase(0, 17 * MIN), "the eye still has it as the ring clears");
        assertEquals(Optional.empty(), s.phase(1, 20 * MIN), "the first ring is clear after its 4 minutes");
        assertEquals(Optional.of(Phase.EASING), s.phase(0, 20 * MIN));
        assertEquals(Optional.empty(), s.phase(2, 10 * MIN), "nothing outside the reach");
        assertEquals(0, s.intensity(EYE.offset(2, 0), 10 * MIN));
    }

    @Test
    void strengthRampsUpAndFadesOut() {
        Storm s = storm(0.6f);
        assertEquals(0, s.intensity(EYE, 2 * MIN), 1e-6, "nothing in the warning");
        assertEquals(0.3, s.intensity(EYE, 3 * MIN + MIN / 2), 1e-4, "half way up the minute's ramp");
        assertEquals(0.6, s.intensity(EYE, 10 * MIN), 1e-6, "full: the region's own strength");
        assertEquals(0.3, s.intensity(EYE, 18 * MIN + 2 * MIN), 1e-4, "half way through clearing");
        assertEquals(0, s.intensity(EYE, 22 * MIN), 1e-6);
    }

    @Test
    void noStraightLineAtARegionsEdge() {
        Storm s = storm();
        long now = 4 * MIN; // the eye has it, the first ring does not yet
        double edgeX = (EYE.x() + 1) * (double) SIZE; // the eye's east edge
        double z = EYE.minBlockZ() + SIZE / 2.0;
        assertEquals(1, s.intensity(edgeX - Storm.EDGE_BLEND - 1, z, now, SIZE), 1e-6, "well inside the eye: all of it");
        assertEquals(0.5, s.intensity(edgeX, z, now, SIZE), 1e-6, "on the edge: half each");
        assertEquals(0.5, s.intensity(edgeX - 1e-6, z, now, SIZE), 1e-4, "the same from the other side");
        assertEquals(0.25, s.intensity(edgeX + Storm.EDGE_BLEND / 2, z, now, SIZE), 1e-4);
        assertEquals(0, s.intensity(edgeX + Storm.EDGE_BLEND + 1, z, now, SIZE), 1e-6, "past the blend: the ring's own, still none");
        // Just outside the eye, where the ring is still waiting, it reports the ring's phase.
        Storm.Here h = s.here(edgeX + 4, z, now, SIZE);
        assertNotNull(h);
        assertEquals(Phase.WARNING, h.phase());
        assertTrue(h.intensity() > 0);
        // Outside the reach, near its edge, the blend brings it in under the neighbour's phase; farther out nothing.
        long full = 10 * MIN;
        double outerEdge = (EYE.x() + 2) * (double) SIZE;
        Storm.Here past = s.here(outerEdge + 4, z, full, SIZE);
        assertNotNull(past);
        assertEquals(Phase.ACTIVE, past.phase());
        assertNull(s.here(outerEdge + Storm.EDGE_BLEND + 4, z, full, SIZE));
    }

    @Test
    void aSurgeOrACommandMakesItClearAtOnce() {
        Storm s = storm();
        s.easeNow(10 * MIN);
        assertEquals(Storm.Stage.EASING, s.stage(10 * MIN));
        assertEquals(10 * MIN, s.easeStart(0));
        assertEquals(10 * MIN, s.easeStart(1));
        assertEquals(14 * MIN, s.end());
        assertEquals(0.5, s.intensity(EYE, 12 * MIN), 1e-4);

        // In the warning nothing has arrived: it is over at once, every stage still in order.
        Storm w = storm();
        w.easeNow(MIN);
        assertFalse(w.reaches(0));
        assertEquals(Storm.Stage.OVER, w.stage(MIN));
        assertEquals(Optional.empty(), w.phase(0, MIN));
    }

    @Test
    void aShortStormStillReachesItsOuterRing() {
        Long2FloatOpenHashMap strengths = new Long2FloatOpenHashMap();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) strengths.put(EYE.offset(dx, dz).asLong(), 1f);
        // Active 5 minutes with 2 rings at 2 minutes each would never reach the outer ring: the spread shortens.
        Storm s = new Storm(Disasters.ASH_STORM, OVERWORLD, EYE, 2, 0, MIN, 5 * MIN, 2 * MIN, 0, MIN, strengths, 0, 1);
        assertTrue(s.reaches(2));
        assertTrue(s.arrival(2) < s.easeStart(2));
    }

    @Test
    void itFitsItsCalm() {
        Storm s = storm(); // over at 22 minutes, the eye clearing from 18
        assertFalse(s.fit(30 * MIN, 5 * MIN), "it fits already");
        assertTrue(s.fit(20 * MIN, 5 * MIN));
        assertEquals(16 * MIN, s.easeStart(0), "it begins clearing an easing before the deadline");
        assertEquals(20 * MIN, s.end());
        assertFalse(s.fit(20 * MIN, 6 * MIN), "fitting again changes nothing");
        assertTrue(s.fit(5 * MIN, 8 * MIN), "past it already: it clears now");
        assertEquals(8 * MIN, s.easeStart(0));
        assertEquals(12 * MIN, s.end());
    }

    @Test
    void itsSignsShowBeforeItAndAroundIt() {
        Storm s = storm(); // warning 0-3 minutes, the eye reached at 3 and clearing from 18, the ring from 16; over at 22
        double x = EYE.minBlockX() + SIZE / 2.0, z = EYE.minBlockZ() + SIZE / 2.0;
        assertEquals(0, s.signs(x, z, 0, SIZE), 1e-6, "nothing as the warning begins");
        assertEquals(0.5, s.signs(x, z, 3 * MIN / 2, SIZE), 1e-4, "half way through it");
        assertEquals(1, s.signs(x, z, 3 * MIN, SIZE), 1e-4, "all there as it arrives");
        assertEquals(0.5, s.signs(x, z, 3 * MIN + MIN / 2, SIZE), 1e-4, "giving way as the storm itself comes up");
        assertEquals(0, s.signs(x, z, 5 * MIN, SIZE), 1e-6, "the storm itself is all there is");
        // Past the regions it covers (a ring of one), thinning out over one region.
        double edge = (EYE.x() + 2) * (double) SIZE;
        assertEquals(1, s.signs(edge - 1, z, 3 * MIN, SIZE), 1e-4);
        assertEquals(0.5, s.signs(edge + SIZE / 2.0, z, 10 * MIN, SIZE), 1e-4);
        assertEquals(0, s.signs(edge + SIZE, z, 10 * MIN, SIZE), 1e-6);
        assertEquals(0.25, s.signs(edge + SIZE / 2.0, z, 19 * MIN, SIZE), 1e-4, "half gone, half way through the whole's clearing");
        assertEquals(0, s.signs(x, z, 22 * MIN, SIZE), 1e-6, "over");
    }

    @Test
    void nothingPlayersSeeJumps() {
        // Walking out of the eye across both rings' edges, all the while, at a run: neither it nor its signs jump.
        Storm s = storm(0.6f);
        double z = EYE.minBlockZ() + SIZE / 2.0;
        float lastSigns = 0, lastStrength = 0;
        double x = EYE.minBlockX() + SIZE / 2.0;
        for (long t = 0; t < 25 * MIN; t += 10, x += 0.28 * 10 * 0.2) {
            float signs = s.signs(x, z, t, SIZE), strength = s.intensity(x, z, t, SIZE);
            if (t > 0) {
                assertEquals(lastSigns, signs, 0.05, "the signs jump at " + t);
                assertEquals(lastStrength, strength, 0.05, "the storm jumps at " + t);
            }
            lastSigns = signs;
            lastStrength = strength;
        }
        for (long t = 0; t < 25 * MIN; t += 10) assertEquals(s.wind(t), s.wind(t + 10), 1, "the wind swings a degree or more in half a second");
    }

    @Test
    void easingCanBeSetAhead() {
        Storm s = storm();
        assertTrue(s.easeBy(12 * MIN));
        assertEquals(Storm.Stage.ACTIVE, s.stage(11 * MIN));
        assertEquals(Storm.Stage.EASING, s.stage(12 * MIN));
        assertFalse(s.easeBy(14 * MIN), "a later time does not put it off");
        assertEquals(12 * MIN, s.easeStart(0));
    }

    @Test
    void stopsAndSkipsEndIt() {
        Storm s = storm();
        s.endNow();
        assertEquals(Storm.Stage.OVER, s.stage(5 * MIN));
        assertEquals(Optional.empty(), s.phase(0, 5 * MIN));
        assertEquals(0, s.intensity(EYE, 5 * MIN));
    }

    @Test
    void arrivingNowMovesTheTimeLineUp() {
        Storm s = storm();
        s.arriveNow(MIN);
        assertEquals(Storm.Stage.ACTIVE, s.stage(MIN));
        assertEquals(3 * MIN, s.arrival(1));
        assertEquals(20 * MIN, s.end());
    }

    @Test
    void shiftingMovesEveryTime() {
        Storm s = storm();
        s.easeNow(10 * MIN);
        s.shift(100);
        assertEquals(3 * MIN + 100, s.arrival(0));
        assertEquals(10 * MIN + 100, s.easeStart(0));
    }

    /** As in a world a few seconds old, when a test makes minutes of it pass. */
    @Test
    void madeToClearItStaysSoHoweverFarItsTimesAreMoved() {
        Storm s = storm();
        s.easeNow(4 * MIN);
        s.shift(-6 * MIN); // it began clearing at -2
        assertEquals(-2 * MIN, s.easeStart(0));
        assertEquals(Storm.Stage.EASING, s.stage(0));
        assertEquals(Storm.Stage.OVER, s.stage(2 * MIN));
        assertEquals(-2 * MIN, Storm.load(s.save()).easeStart(0));
        assertEquals(18 * MIN, Storm.load(storm().save()).easeStart(0), "one nothing made clear was made to by a save");
        CompoundTag old = storm().save();
        old.putLong("forced_ease", -1);
        assertEquals(18 * MIN, Storm.load(old).easeStart(0), "the first saves' -1 was taken for a time");
    }

    @Test
    void savesAndLoads() {
        Storm s = storm(0.6f);
        s.easeNow(12 * MIN);
        s.arrived.add(EYE.asLong());
        s.posted = Storm.Stage.EASING;
        UUID told = UUID.randomUUID();
        UUID hinted = UUID.randomUUID();
        s.told.add(told);
        s.hinted.add(hinted);
        Storm back = Storm.load(s.save());
        assertNotNull(back);
        assertEquals(s.kind(), back.kind());
        assertEquals(s.dimension(), back.dimension());
        assertEquals(s.eye(), back.eye());
        assertEquals(s.index(), back.index());
        assertEquals(s.wind(), back.wind());
        assertEquals(s.end(), back.end());
        for (long t = 0; t < 30 * MIN; t += MIN / 2) {
            assertEquals(s.stage(t), back.stage(t));
            assertEquals(s.intensity(EYE.offset(1, 0), t), back.intensity(EYE.offset(1, 0), t), 1e-6);
        }
        assertTrue(back.arrived.contains(EYE.asLong()));
        assertEquals(Storm.Stage.EASING, back.posted);
        assertTrue(back.told.contains(told) && back.told.size() == 1, "who was told it arrived was not kept");
        assertTrue(back.hinted.contains(hinted) && back.hinted.size() == 1, "who was told about the open sky was not kept");
    }
}
