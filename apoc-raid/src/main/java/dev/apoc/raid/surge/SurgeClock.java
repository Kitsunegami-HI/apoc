package dev.apoc.raid.surge;

import dev.apoc.lib.region.SurgePhase;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The server-wide surge clock (design doc: corpses and surges): calm, warning, waves, ebb, aftermath, over and over,
 * counted in the world's active time. Kept with the world (the overworld's {@code data/apoc_raid_surge.dat}), so a
 * restart picks up where it stood. {@link #advance} is all a tick costs: one comparison, unless a phase or a wave is due.
 */
public final class SurgeClock extends SavedData {
    public static final String ID = "apoc_raid_surge";
    /** Most steps one call takes, so a clock far behind catches up over a few ticks rather than all in one. */
    private static final int MAX_STEPS = 64;

    /** What the clock did: a phase began, or a wave came. */
    public sealed interface Step {
        /** @param surge which surge this is, from 1 (it counts up as each one leaves the calm) */
        record Phase(SurgePhase from, SurgePhase to, int surge) implements Step {}

        /** @param index which wave of this surge, from 1 */
        record Wave(int index) implements Step {}
    }

    private SurgePhase phase = SurgePhase.CALM;
    private long phaseStart;
    /** When the phase ends; negative until the clock first runs. */
    private long phaseEnd = -1;
    private int surge;
    private int wave;
    private long nextWaveAt;
    private int debt;

    public SurgeClock() {}

    public static SavedData.Factory<SurgeClock> factory() {
        return new SavedData.Factory<>(SurgeClock::new, SurgeClock::load, null);
    }

    static SurgeClock of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), ID);
    }

    public static SurgeClock load(CompoundTag tag, HolderLookup.Provider registries) {
        SurgeClock c = new SurgeClock();
        c.phase = byName(tag.getString("phase"));
        c.phaseStart = tag.getLong("phase_start");
        c.phaseEnd = tag.contains("phase_end") ? tag.getLong("phase_end") : -1;
        c.surge = tag.getInt("surge");
        c.wave = tag.getInt("wave");
        c.nextWaveAt = tag.getLong("next_wave_at");
        c.debt = tag.getInt("debt");
        return c;
    }

    private static SurgePhase byName(String name) {
        for (SurgePhase p : SurgePhase.values()) if (p.getSerializedName().equals(name)) return p;
        return SurgePhase.CALM;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putString("phase", phase.getSerializedName());
        tag.putLong("phase_start", phaseStart);
        tag.putLong("phase_end", phaseEnd);
        tag.putInt("surge", surge);
        tag.putInt("wave", wave);
        tag.putLong("next_wave_at", nextWaveAt);
        tag.putInt("debt", debt);
        return tag;
    }

    /**
     * Moves the clock to active tick {@code now}: every phase that ended begins the next one, at the moment the last one
     * ended, and every wave due comes. A clock that has never run starts a calm at {@code now}.
     */
    public List<Step> advance(long now, SurgeRules rules, RandomSource random) {
        List<Step> steps = new ArrayList<>();
        if (phaseEnd < 0) {
            phase = SurgePhase.CALM;
            phaseStart = now;
            phaseEnd = now + rules.length(SurgePhase.CALM, random);
            setDirty();
        }
        while (steps.size() < MAX_STEPS) {
            if (phase == SurgePhase.WAVE && nextWaveAt <= now && nextWaveAt < phaseEnd) {
                wave++;
                nextWaveAt += rules.waveIntervalTicks();
                steps.add(new Step.Wave(wave));
                setDirty();
                continue;
            }
            if (now < phaseEnd) break;
            enter(SurgeRules.next(phase), phaseEnd, rules, random, steps);
        }
        return steps;
    }

    /** Begins {@code to} at {@code now}, whatever phase the clock is in (an admin's command). */
    public List<Step> force(SurgePhase to, long now, SurgeRules rules, RandomSource random) {
        List<Step> steps = new ArrayList<>();
        enter(to, now, rules, random, steps);
        steps.addAll(advance(now, rules, random));
        return steps;
    }

    private void enter(SurgePhase to, long at, SurgeRules rules, RandomSource random, List<Step> steps) {
        SurgePhase from = phase;
        if (from == SurgePhase.CALM && to != SurgePhase.CALM) surge++;
        phase = to;
        phaseStart = at;
        phaseEnd = at + rules.length(to, random);
        if (to == SurgePhase.WAVE) {
            wave = 0;
            nextWaveAt = at;
        }
        if (from != to) steps.add(new Step.Phase(from, to, surge)); // stopping a calm only restarts it
        setDirty();
    }

    public SurgePhase phase() {
        return phase;
    }

    /** Active ticks left in the phase. */
    public long left(long now) {
        return Math.max(0, phaseEnd - now);
    }

    /** Active ticks since the phase began. */
    public long elapsed(long now) {
        return Math.max(0, now - phaseStart);
    }

    /** How long the phase lasts in all. */
    public long length() {
        return Math.max(1, phaseEnd - phaseStart);
    }

    /** The current or last surge, from 1; 0 before the first. */
    public int surge() {
        return surge;
    }

    /** The last wave of this surge, from 1. */
    public int wave() {
        return wave;
    }

    /** Surge monsters carried over to the next surge's first wave. */
    public int debt() {
        return debt;
    }

    public void addDebt(int monsters) {
        if (monsters <= 0) return;
        debt += monsters;
        setDirty();
    }

    /** The debt, now paid: it comes with this wave. */
    public int takeDebt() {
        int d = debt;
        debt = 0;
        if (d != 0) setDirty();
        return d;
    }
}
