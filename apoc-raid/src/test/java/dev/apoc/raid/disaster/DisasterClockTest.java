package dev.apoc.raid.disaster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.raid.RaidSounds;
import dev.apoc.raid.surge.Surges;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class DisasterClockTest {
    private static final long MIN = DisasterKind.TICKS_PER_MINUTE;
    private static final long LENGTH = 100 * MIN;

    private static Optional<DisasterClock.Calm> surge(DisasterClock c, long now, Surges.Calm calm) {
        return c.calm(now, true, Optional.of(calm), () -> LENGTH, now);
    }

    private static Optional<DisasterClock.Calm> own(DisasterClock c, long now) {
        return c.calm(now, false, Optional.empty(), () -> LENGTH, now);
    }

    @Test
    void eachSurgeCalmIsRolledForOnce() {
        DisasterClock c = new DisasterClock();
        Surges.Calm seven = new Surges.Calm(7, 0, 100 * MIN);
        assertFalse(surge(c, MIN, seven).orElseThrow().rolled());
        c.markRolled();
        assertTrue(surge(c, 2 * MIN, seven).orElseThrow().rolled());
        assertEquals(7, c.surgeCalmRolled());
        assertFalse(surge(c, 3 * MIN, new Surges.Calm(8, 120 * MIN, 220 * MIN)).orElseThrow().rolled(), "the next calm is new");
        assertTrue(c.calm(3 * MIN, true, Optional.empty(), () -> LENGTH, 0).isEmpty(), "no calm while a surge is on");
    }

    @Test
    void switchingTheSurgeOffAndOnRollsNoCalmTwice() {
        DisasterClock c = new DisasterClock();
        Surges.Calm seven = new Surges.Calm(7, 0, 100 * MIN);
        surge(c, 10 * MIN, seven);
        c.markRolled();

        // Off: the schedule's own calm goes on with what is left of the surge's, already rolled for.
        DisasterClock.Calm going = own(c, 20 * MIN).orElseThrow();
        assertTrue(c.onOwn());
        assertEquals(0, going.start());
        assertEquals(100 * MIN, going.end());
        assertTrue(going.rolled(), "the calm under way was rolled for again");

        // Its next calm is new, from where that one ended.
        DisasterClock.Calm next = own(c, 100 * MIN).orElseThrow();
        assertEquals(100 * MIN, next.start());
        assertEquals(200 * MIN, next.end());
        assertFalse(next.rolled());
        c.markRolled();
        assertTrue(own(c, 110 * MIN).orElseThrow().rolled());

        // On again in calm 7 (the surge clock stood still): not rolled for a third time.
        assertTrue(surge(c, 120 * MIN, new Surges.Calm(7, 110 * MIN, 210 * MIN)).orElseThrow().rolled());
        assertFalse(c.onOwn());
    }

    @Test
    void aRollInTheCalmGoingOnCountsForTheSurgeCalm() {
        DisasterClock c = new DisasterClock();
        Surges.Calm seven = new Surges.Calm(7, 0, 100 * MIN);
        surge(c, 5 * MIN, seven); // seen, not rolled for yet
        assertFalse(own(c, 6 * MIN).orElseThrow().rolled());
        c.markRolled();
        assertEquals(7, c.surgeCalmRolled(), "rolled while the surge was off, the surge calm does not know");
        assertTrue(surge(c, 7 * MIN, seven).orElseThrow().rolled());
    }

    @Test
    void anOwnCalmBeginsAfterWhatIsUnderWay() {
        DisasterClock c = new DisasterClock();
        // Off with no surge calm to go on with (the surge stood in its waves): a new calm, once the disaster is over.
        DisasterClock.Calm calm = c.calm(10 * MIN, false, Optional.empty(), () -> LENGTH, 25 * MIN).orElseThrow();
        assertEquals(25 * MIN, calm.start());
        assertEquals(125 * MIN, calm.end());
        assertFalse(calm.rolled());
    }

    @Test
    void savesAndLoads() {
        DisasterClock c = new DisasterClock();
        surge(c, MIN, new Surges.Calm(3, 0, 100 * MIN));
        c.markRolled();
        own(c, 2 * MIN);
        CompoundTag tag = c.save(new CompoundTag(), null);
        DisasterClock back = DisasterClock.load(tag, null);
        assertEquals(3, back.surgeCalmRolled());
        assertTrue(back.onOwn());
        assertTrue(back.ownRolled());
        assertEquals(c.ownCalmEnd(), back.ownCalmEnd());
    }

    @Test
    void aPlanOfTheScheduleOwnCalmDoesNotComeIntoARolledSurgeCalm() {
        ResourceLocation ash = ResourceLocation.fromNamespaceAndPath("apoc_raid", "ash_storm");
        DisasterClock c = new DisasterClock();
        Surges.Calm seven = new Surges.Calm(7, 0, 100 * MIN);
        surge(c, 10 * MIN, seven);
        c.markRolled();
        own(c, 20 * MIN); // goes on with calm 7
        own(c, 100 * MIN); // a calm of its own
        c.markRolled();
        c.plannedKind = ash;
        surge(c, 110 * MIN, new Surges.Calm(7, 110 * MIN, 210 * MIN)); // the surge back on, still in calm 7
        assertEquals(null, c.plannedKind(), "a plan of the schedule's own calm came into calm 7, which had its roll");

        // A plan made in the calm that went on with calm 7 is calm 7's own, and stays.
        DisasterClock d = new DisasterClock();
        surge(d, 10 * MIN, seven);
        own(d, 20 * MIN);
        d.markRolled();
        d.plannedKind = ash;
        surge(d, 30 * MIN, new Surges.Calm(7, 30 * MIN, 120 * MIN));
        assertEquals(ash, d.plannedKind(), "calm 7's own plan was dropped as the surge came back on");
    }

    @Test
    void theFirstSavesWithACalmOfTheirOwnGoOnWithIt() {
        CompoundTag old = new CompoundTag();
        old.putLong("rolled_for", -2);
        old.putLong("own_calms", 2);
        old.putLong("own_calm_start", 10 * MIN);
        old.putLong("own_calm_end", 110 * MIN);
        DisasterClock c = DisasterClock.load(old, null);
        assertTrue(c.onOwn());
        DisasterClock.Calm calm = own(c, 20 * MIN).orElseThrow();
        assertEquals(110 * MIN, calm.end(), "the saved calm was not gone on with");
        assertTrue(calm.rolled(), "the saved calm was rolled for again");
    }

    @Test
    void theFirstSavesStillLoad() {
        CompoundTag old = new CompoundTag();
        old.putLong("rolled_for", 5);
        DisasterClock c = DisasterClock.load(old, null);
        assertEquals(5, c.surgeCalmRolled());
        CompoundTag ownOld = new CompoundTag();
        ownOld.putLong("rolled_for", -2);
        ownOld.putLong("own_calms", 2);
        assertTrue(DisasterClock.load(ownOld, null).ownRolled());
    }

    @Test
    void aWarningSoundOnlyAResourcePackNamesStillPlays() {
        assertTrue(RaidSounds.event(SoundEvents.RAID_HORN.value().getLocation()) == SoundEvents.RAID_HORN.value(),
                "a registered sound is not the registered event");
        ResourceLocation packOnly = ResourceLocation.fromNamespaceAndPath("somepack", "disaster/howl");
        SoundEvent made = RaidSounds.event(packOnly);
        assertEquals(packOnly, made.getLocation());
    }
}
