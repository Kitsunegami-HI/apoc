package dev.apoc.raid.surge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class SurgeClockTest {
    private static final SurgeRules R = SurgeRules.DEFAULT;
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace("overworld"));
    private static final ResourceKey<Level> NETHER = ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace("the_nether"));
    private static final long MINUTE = SurgeRules.TICKS_PER_MINUTE;

    /** Runs the clock tick by tick from {@code from} to {@code to}, collecting what it did. */
    private static List<SurgeClock.Step> run(SurgeClock clock, long from, long to, RandomSource random) {
        List<SurgeClock.Step> steps = new ArrayList<>();
        for (long t = from; t <= to; t++) steps.addAll(clock.advance(t, R, random));
        return steps;
    }

    @Test
    void aSurgeGoesThroughEveryPhaseInTurn() {
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(1);
        assertTrue(clock.advance(0, R, random).isEmpty(), "starting the clock did something");
        assertEquals(SurgePhase.CALM, clock.phase());
        long calm = clock.length();
        assertTrue(calm >= 85 * MINUTE && calm <= 115 * MINUTE, "a calm of " + calm / MINUTE + " minutes");

        List<SurgeClock.Step> steps = run(clock, 1, calm + (5 + 10 + 2 + 15) * MINUTE + 5, random);
        List<SurgeClock.Step.Phase> phases = steps.stream().filter(s -> s instanceof SurgeClock.Step.Phase)
                .map(s -> (SurgeClock.Step.Phase) s).toList();
        assertEquals(List.of(
                new SurgeClock.Step.Phase(SurgePhase.CALM, SurgePhase.WARNING, 1),
                new SurgeClock.Step.Phase(SurgePhase.WARNING, SurgePhase.WAVE, 1),
                new SurgeClock.Step.Phase(SurgePhase.WAVE, SurgePhase.EBB, 1),
                new SurgeClock.Step.Phase(SurgePhase.EBB, SurgePhase.AFTERMATH, 1),
                new SurgeClock.Step.Phase(SurgePhase.AFTERMATH, SurgePhase.CALM, 1)), phases);
        // Waves every 45 seconds over 10 minutes, the first as the waves begin: 0, 45, ... 585 seconds.
        List<SurgeClock.Step.Wave> waves = steps.stream().filter(s -> s instanceof SurgeClock.Step.Wave).map(s -> (SurgeClock.Step.Wave) s).toList();
        assertEquals(14, waves.size());
        assertEquals(1, waves.get(0).index());
        assertEquals(14, waves.get(13).index());
        assertEquals(SurgePhase.WAVE, phases.get(1).to());
        assertTrue(steps.indexOf(waves.get(0)) == steps.indexOf(phases.get(1)) + 1, "the first wave did not come as the waves began");
        assertEquals(SurgePhase.CALM, clock.phase());
    }

    @Test
    void wavesComeOnTime() {
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(2);
        clock.force(SurgePhase.WAVE, 1000, R, random);
        assertEquals(1, clock.wave());
        assertTrue(run(clock, 1001, 1000 + 899, random).isEmpty());
        assertEquals(List.of(new SurgeClock.Step.Wave(2)), clock.advance(1000 + 900, R, random));
        assertEquals(List.of(new SurgeClock.Step.Wave(3)), run(clock, 1000 + 901, 1000 + 1800, random));
    }

    /** From the end of one surge to that of the next: from the calm on the clock knows both to the tick, before that it goes by what is usual. */
    @Test
    void whereTheMapStandsBetweenTwoRefreshes() {
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(4);
        clock.advance(1000, R, random);
        long end = 1000 + clock.length() + (5 + 10 + 2) * MINUTE;
        assertEquals(new RegionQuery.Cycle(0, end - 1000), clock.cycle(1000, R));
        run(clock, 1001, end - 1, random);
        assertEquals(SurgePhase.EBB, clock.phase());
        assertEquals(new RegionQuery.Cycle(end - 1 - 1000, 1), clock.cycle(end - 1, R));
        // The surge is over, and all is new; the calm to come is a shorter one, by the season.
        clock.advance(end, R, random);
        assertEquals(new RegionQuery.Cycle(0, clock.length() + 93 * MINUTE + (5 + 10 + 2) * MINUTE), clock.cycle(end, R));
        long calm = end + clock.length();
        run(clock, end + 1, calm, random);
        assertEquals(SurgePhase.CALM, clock.phase());
        assertEquals(new RegionQuery.Cycle(calm - end, clock.length() + (5 + 10 + 2) * MINUTE), clock.cycle(calm, R));
        // Kept with the world, and a pause counts for neither side.
        SurgeClock read = SurgeClock.load(clock.save(new CompoundTag(), null), null);
        assertEquals(clock.cycle(calm, R), read.cycle(calm, R));
        read.advance(calm + 5000, R, random);
        assertEquals(clock.cycle(calm, R), read.cycle(calm + 5000, R));
        // A surge called off is none: nothing was made new by it.
        clock.force(SurgePhase.WARNING, calm + 10, R, random);
        clock.force(SurgePhase.CALM, calm + 20, R, random);
        assertEquals(calm + 20 - end, clock.cycle(calm + 20, R).since());
    }

    @Test
    void theAftermathLastsTenToFifteenMinutes() {
        RandomSource random = RandomSource.create(3);
        for (int i = 0; i < 200; i++) {
            long length = R.length(SurgePhase.AFTERMATH, 1, random);
            assertTrue(length >= 10 * MINUTE && length <= 15 * MINUTE, length / MINUTE + " minutes");
        }
        assertEquals(5 * MINUTE, R.length(SurgePhase.WARNING, 1, random));
        assertEquals(900, R.waveIntervalTicks());
    }

    /** The surge switched off for twenty active hours: switched on again, the clock goes on where it stood, nothing played back. */
    @Test
    void timeTheClockWasNotRunIsAPause() {
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(4);
        clock.advance(0, R, random);
        clock.force(SurgePhase.WAVE, 10, R, random);
        run(clock, 11, 1000, random);
        long left = clock.left(1000);
        int surge = clock.surge(), wave = clock.wave();
        long back = 1000 + 20 * 60 * MINUTE;
        assertTrue(clock.advance(back, R, random).isEmpty(), "the clock played back what it missed");
        assertEquals(SurgePhase.WAVE, clock.phase());
        assertEquals(left, clock.left(back), "the waves did not go on where they stood");
        assertEquals(surge, clock.surge());
        assertEquals(wave, clock.wave());
        // And on from there, a tick at a time, as before.
        List<SurgeClock.Step> steps = run(clock, back + 1, back + R.waveIntervalTicks(), random);
        assertEquals(List.of(new SurgeClock.Step.Wave(wave + 1)), steps);
    }

    /** Waves due more than an interval ago are dropped: one late call brings the latest only. */
    @Test
    void aWaveMoreThanAnIntervalLateIsDropped() {
        SurgeRules quick = new SurgeRules(true, 100, 15, 5, 10, 0.25, 2, 10, 15, 0.5, 0.5, 4, R.season());
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(7);
        clock.force(SurgePhase.WAVE, 1000, quick, random);
        assertEquals(1, clock.wave());
        // Waves 2, 3 and 4 were due at 1005, 1010 and 1015; a gap under PAUSE_TICKS is no pause.
        assertEquals(List.of(new SurgeClock.Step.Wave(2)), clock.advance(1000 + SurgeClock.PAUSE_TICKS - 1, quick, random));
        assertEquals(List.of(new SurgeClock.Step.Wave(3)), clock.advance(1000 + SurgeClock.PAUSE_TICKS, quick, random), "the next was due at 1020");
    }

    /** A clock saved before it kept the tick it last ran at goes on from the end of the phase it stood in. */
    @Test
    void anOldSaveResumesAtTheEndOfItsPhase() {
        CompoundTag tag = new CompoundTag();
        tag.putString("phase", "warning");
        tag.putLong("phase_start", 0);
        tag.putLong("phase_end", 6000);
        tag.putInt("surge", 3);
        SurgeClock clock = SurgeClock.load(tag, null);
        List<SurgeClock.Step> steps = clock.advance(500_000, R, RandomSource.create(8));
        assertEquals(List.of(new SurgeClock.Step.Phase(SurgePhase.WARNING, SurgePhase.WAVE, 3), new SurgeClock.Step.Wave(1)), steps);
        assertEquals(10 * MINUTE, clock.left(500_000));
    }

    @Test
    void forcingStartsASurgeAndStoppingEndsIt() {
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(5);
        clock.advance(0, R, random);
        assertEquals(List.of(new SurgeClock.Step.Phase(SurgePhase.CALM, SurgePhase.WARNING, 1)), clock.force(SurgePhase.WARNING, 10, R, random));
        assertEquals(SurgePhase.WARNING, clock.phase());
        assertEquals(5 * MINUTE, clock.left(10));
        clock.force(SurgePhase.CALM, 20, R, random);
        assertEquals(SurgePhase.CALM, clock.phase());
        clock.force(SurgePhase.WAVE, 30, R, random);
        assertEquals(2, clock.surge(), "a surge started straight into its waves did not count");
    }

    @Test
    void debtAndStateAreKept() {
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(6);
        clock.advance(0, R, random);
        clock.force(SurgePhase.WAVE, 50, R, random);
        clock.addDebt(OVERWORLD, 3L, 7);
        clock.addDebt(OVERWORLD, -4L, 2);
        clock.addDebt(NETHER, 3L, 1);
        SurgeClock back = SurgeClock.load(clock.save(new CompoundTag(), null), null);
        assertEquals(SurgePhase.WAVE, back.phase());
        assertEquals(clock.left(60), back.left(60));
        assertEquals(1, back.surge());
        assertEquals(1, back.wave());
        assertEquals(10, back.debt());
        assertEquals(7, back.debt(OVERWORLD, 3L));
        assertEquals(1, back.debt(NETHER, 3L), "the same region in another dimension is owed apart");
        assertEquals(5, back.payDebt(OVERWORLD, 3L, 5));
        assertEquals(2, back.payDebt(OVERWORLD, 3L, 9), "paid off more than was owed");
        assertEquals(0, back.payDebt(OVERWORLD, 5L, 9), "paid off where nothing was owed");
        assertEquals(0, back.debt(OVERWORLD, 3L));
        assertEquals(2, back.debt(OVERWORLD, -4L), "paying one region paid another");
        assertEquals(3, back.debt());
        back.addDebt(OVERWORLD, 3L, 50, 60);
        back.addDebt(OVERWORLD, 3L, 50, 60);
        assertEquals(60, back.debt(OVERWORLD, 3L), "a region owed past the cap");
        back.addDebt(OVERWORLD, -4L, 70, 60);
        assertEquals(60, back.debt(OVERWORLD, -4L), "one withdrawal past the cap");
        back.payDebt(OVERWORLD, 3L, 60);
        back.payDebt(OVERWORLD, -4L, 60);
        UUID horde = new UUID(1, 2);
        clock.addHorde(NETHER, horde);
        SurgeClock withHorde = SurgeClock.load(clock.save(new CompoundTag(), null), null);
        assertEquals(Map.of(horde, NETHER), withHorde.takeHordes(), "a wave's horde was not kept with the world");
        assertTrue(withHorde.takeHordes().isEmpty(), "taking the hordes did not clear them");
        assertTrue(back.advance(60, R, random).isEmpty() && back.left(60) == clock.left(60), "a reload read as a pause");
    }

    /** The carry-over is rounded once over all regions: halves do not each round up. */
    @Test
    void theCarryOverIsRoundedOnce() {
        assertEquals(5, Arrays.stream(R.carried(new int[] {1, 1, 1, 1, 1, 1, 1, 1, 1, 1})).sum(), "ten alone, one each");
        assertArrayEquals(new int[] {2}, R.carried(new int[] {3}), "three in one region");
        assertArrayEquals(new int[] {2, 1}, R.carried(new int[] {3, 2}), "five over two regions");
        assertArrayEquals(new int[] {0, 0}, R.carried(new int[] {0, 0}));
        assertArrayEquals(new int[] {}, R.carried(new int[] {}));
    }

    @Test
    void theFogThickensThroughTheWarningAndClearsInTheAftermath() {
        List<ResourceLocation> dims = List.of(ResourceLocation.withDefaultNamespace("overworld"));
        SurgeSync warning = new SurgeSync(SurgePhase.WARNING, 0, 6000, 2, 6, dims);
        assertEquals(0, warning.intensity(0), 1e-6);
        assertEquals(0.5, warning.intensity(3000), 1e-6);
        assertEquals(1, warning.intensity(6000), 1e-6);
        assertEquals(1, warning.intensity(9000), 1e-6);
        assertEquals(0.5, new SurgeSync(SurgePhase.WARNING, 2000, 6000, 2, 6, dims).intensity(1000), 1e-6);
        assertEquals(1, new SurgeSync(SurgePhase.WAVE, 0, 12000, 2, 6, dims).intensity(5), 1e-6);
        assertEquals(1, new SurgeSync(SurgePhase.EBB, 0, 2400, 2, 6, dims).intensity(5), 1e-6);
        SurgeSync after = new SurgeSync(SurgePhase.AFTERMATH, 0, 15000, 2, 6, dims);
        assertEquals(1, after.intensity(0), 1e-6);
        assertEquals(0, after.intensity(SurgeSync.CLEAR_TICKS), 1e-6);
        assertEquals(0, new SurgeSync(SurgePhase.CALM, 0, 100, 2, 6, dims).intensity(50), 1e-6);
        // Never a jump: one tick moves it by a tiny step at most.
        for (int t = 0; t < 6000; t++) assertTrue(Math.abs(warning.intensity(t + 1) - warning.intensity(t)) < 0.001);
    }

    /** A stop mid-wave says "none" at once; what is drawn fades out over FADE_TICKS, never faster than the 6 ticks asked for. */
    @Test
    void theDrawnFogFadesWhateverTheServerSays() {
        float shown = 1;
        int ticks = 0;
        while (shown > 0) {
            float next = SurgeSync.approach(shown, 0);
            assertTrue(shown - next <= 1f / SurgeSync.FADE_TICKS + 1e-6, "one tick moved the fog by " + (shown - next));
            shown = next;
            ticks++;
        }
        assertTrue(ticks >= SurgeSync.FADE_TICKS && ticks <= SurgeSync.FADE_TICKS + 1, "faded out in " + ticks + " ticks"); // float steps
        assertTrue(ticks >= 6);
        assertEquals(1f / SurgeSync.FADE_TICKS, SurgeSync.approach(0, 1), 1e-6);
        assertEquals(0.5f, SurgeSync.approach(0.5f - 0.001f, 0.5f), 1e-6, "it overshot its target");
    }

    @Test
    void theSyncSurvivesTheWire() {
        SurgeSync sync = new SurgeSync(SurgePhase.EBB, 123, 2400, 2, 6, List.of(ResourceLocation.withDefaultNamespace("overworld"),
                ResourceLocation.fromNamespaceAndPath("pack", "surface")));
        var buf = Unpooled.buffer();
        SurgeSync.STREAM_CODEC.encode(buf, sync);
        assertEquals(sync, SurgeSync.STREAM_CODEC.decode(buf));
    }

    /** A season has six surges, each larger than the last and sooner after it; then a long calm, and the next begins anew. */
    @Test
    void aSeasonGrowsAndThenThereIsPeace() {
        SurgeRules even = new SurgeRules(true, 100, 0, 5, 10, 45, 2, 10, 10, 0.5, 0.5, 4, R.season());
        SurgeClock clock = new SurgeClock();
        RandomSource random = RandomSource.create(7);
        clock.advance(0, even, random);
        long now = 0;
        List<Double> calms = new ArrayList<>();
        for (int surge = 1; surge <= 8; surge++) {
            assertEquals(SurgePhase.CALM, clock.phase());
            calms.add((double) clock.length() / MINUTE);
            // Tick by tick would take long: from each phase's end to the next's.
            for (int phase = 0; phase < 5; phase++) {
                now += clock.left(now);
                clock.advance(now - SurgeClock.PAUSE_TICKS / 2, even, random);
                clock.force(SurgeRules.next(clock.phase()), now, even, random);
            }
            assertEquals(surge, clock.surge());
        }
        double[] expected = {100, 93, 86.49, 80.44, 74.81, 69.57, 150, 93};
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], calms.get(i), 0.01, "the calm before surge " + (i + 1));
        assertEquals(List.of(1, 2, 6, 1, 2), java.util.stream.Stream.of(1, 2, 6, 7, 8).map(R::inSeason).toList());
        assertEquals(1, R.scale(1));
        assertEquals(1.05, R.scale(2), 1e-9);
        assertEquals(Math.pow(1.05, 5), R.scale(6), 1e-9);
        assertEquals(1, R.scale(7));
        assertTrue(R.peaceAfter(6) && !R.peaceAfter(0) && !R.peaceAfter(5) && !R.peaceAfter(7));
        SurgeRules without = new SurgeRules(true, 100, 0, 5, 10, 45, 2, 10, 10, 0.5, 0.5, 4, new SurgeRules.Season(0, 2, 0.5, 1000));
        assertEquals(100 * MINUTE, without.length(SurgePhase.CALM, 6, random));
        assertEquals(1, without.scale(9));
        assertEquals(9, without.inSeason(9));
        assertTrue(!without.peaceAfter(9));
        assertTrue(new SurgeSync(SurgePhase.CALM, 0, 100, 6, 6, List.of()).peace() && !new SurgeSync(SurgePhase.CALM, 0, 100, 5, 6, List.of()).peace()
                && !new SurgeSync(SurgePhase.WAVE, 0, 100, 6, 6, List.of()).peace() && !new SurgeSync(SurgePhase.CALM, 0, 100, 0, 0, List.of()).peace());
    }
}
