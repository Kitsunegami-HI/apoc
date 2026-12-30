package dev.apoc.raid.surge;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * The server-wide surge clock (design doc: corpses and surges): calm, warning, waves, ebb, aftermath, over and over,
 * counted in the world's active time. Kept with the world (the overworld's {@code data/apoc_raid_surge.dat}), so a
 * restart picks up where it stood. {@link #advance} is all a tick costs: one comparison, unless a phase or a wave is due.
 */
public final class SurgeClock extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String ID = "apoc_raid_surge";
    /** Most steps one call takes (a safety net: the clock never falls behind by more than a tick or so). */
    private static final int MAX_STEPS = 64;
    /**
     * A gap longer than this since the clock last ran means nobody ran it (the surge was off): that time is a pause, not
     * a backlog. Normally the clock runs every tick the world's active time moves.
     */
    static final long PAUSE_TICKS = 20;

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
    /** When the last surge ended, and all of the map was made new; when the clock began, before the first has. */
    private long newSince;
    private int surge;
    private int wave;
    private long nextWaveAt;
    /**
     * Surge monsters owed, by the region they withdrew from (#87): only visits to that region bring them back, so what one
     * player left does not fall on another elsewhere, and nobody's camp is settled while they are away.
     */
    private final Map<ResourceKey<Level>, Long2IntOpenHashMap> debts = new HashMap<>();
    /** The hordes apoc-mobs started for surge waves since the last ebb ended: called back as the next one ends. */
    private final Map<UUID, ResourceKey<Level>> hordes = new LinkedHashMap<>();
    /** The active tick the clock last ran at; negative until it has (and in saves from before it was kept). */
    private long lastSeen = -1;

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
        c.newSince = tag.contains("new_since") ? tag.getLong("new_since") : c.phaseStart;
        c.surge = tag.getInt("surge");
        c.wave = tag.getInt("wave");
        c.nextWaveAt = tag.getLong("next_wave_at");
        // A save from before debts were kept by region had one number for the server: with no region to owe it in, it is let go.
        if (tag.getInt("debt") > 0) LOG.info("Surge: {} carried-over monster(s) from an older save had no region and are let go", tag.getInt("debt"));
        for (Tag t : tag.getList("debts", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) t;
            ResourceLocation dimension = ResourceLocation.tryParse(d.getString("dimension"));
            if (dimension != null) c.addDebt(ResourceKey.create(Registries.DIMENSION, dimension), d.getLong("region"), d.getInt("debt"));
        }
        for (Tag t : tag.getList("hordes", Tag.TAG_COMPOUND)) {
            CompoundTag h = (CompoundTag) t;
            ResourceLocation dimension = ResourceLocation.tryParse(h.getString("dimension"));
            if (dimension != null && h.hasUUID("id")) c.hordes.put(h.getUUID("id"), ResourceKey.create(Registries.DIMENSION, dimension));
        }
        c.lastSeen = tag.contains("last_seen") ? tag.getLong("last_seen") : -1;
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
        tag.putLong("new_since", newSince);
        tag.putInt("surge", surge);
        tag.putInt("wave", wave);
        tag.putLong("next_wave_at", nextWaveAt);
        ListTag list = new ListTag();
        debts.forEach((dimension, byRegion) -> byRegion.long2IntEntrySet().forEach(e -> {
            CompoundTag d = new CompoundTag();
            d.putString("dimension", dimension.location().toString());
            d.putLong("region", e.getLongKey());
            d.putInt("debt", e.getIntValue());
            list.add(d);
        }));
        tag.put("debts", list);
        ListTag hordeList = new ListTag();
        hordes.forEach((id, dimension) -> {
            CompoundTag h = new CompoundTag();
            h.putUUID("id", id);
            h.putString("dimension", dimension.location().toString());
            hordeList.add(h);
        });
        tag.put("hordes", hordeList);
        tag.putLong("last_seen", lastSeen);
        return tag;
    }

    /**
     * Moves the clock to active tick {@code now}: a phase that ended begins the next one, at the moment the last one
     * ended, and a wave due comes. A clock that has never run starts a calm at {@code now}. Time the clock was not run
     * for ({@link #PAUSE_TICKS} or more: the surge was off) does not count: the clock goes on where it stood, so
     * nothing piles up to be played back at once. A wave more than an interval late is dropped; only the latest comes.
     */
    public List<Step> advance(long now, SurgeRules rules, RandomSource random) {
        List<Step> steps = new ArrayList<>();
        resume(now);
        if (phaseEnd < 0) {
            phase = SurgePhase.CALM;
            phaseStart = newSince = now;
            phaseEnd = now + rules.length(SurgePhase.CALM, surge, random);
        }
        while (steps.size() < MAX_STEPS) {
            if (phase == SurgePhase.WAVE && nextWaveAt <= now && nextWaveAt < phaseEnd) {
                long interval = rules.waveIntervalTicks();
                long late = (Math.min(now, phaseEnd - 1) - nextWaveAt) / interval;
                nextWaveAt += (late + 1) * interval;
                wave++;
                steps.add(new Step.Wave(wave));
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
        resume(now);
        enter(to, now, rules, random, steps);
        steps.addAll(advance(now, rules, random));
        return steps;
    }

    /** Shifts the clock past a pause: it was last run longer ago than a tick or so. */
    private void resume(long now) {
        if (phaseEnd >= 0) {
            // A save from before lastSeen was kept: the phase it stood in ends now at the latest.
            long seen = lastSeen >= 0 ? lastSeen : Math.min(now, phaseEnd);
            long gap = now - seen;
            if (gap >= PAUSE_TICKS) {
                phaseStart += gap;
                newSince += gap;
                phaseEnd += gap;
                nextWaveAt += gap;
            }
        }
        lastSeen = now;
        setDirty(); // lastSeen must be saved with the world's active time, or a restart would read as a pause
    }

    private void enter(SurgePhase to, long at, SurgeRules rules, RandomSource random, List<Step> steps) {
        SurgePhase from = phase;
        if (from == SurgePhase.CALM && to != SurgePhase.CALM) surge++;
        phase = to;
        phaseStart = at;
        phaseEnd = at + rules.length(to, surge, random);
        if (to == SurgePhase.AFTERMATH) newSince = at;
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

    /**
     * Where it stands between the end of the last surge, when all of the map was made new, and that of the next. As far as
     * the lengths are drawn: in the aftermath the calm that follows counts as its usual length.
     */
    public RegionQuery.Cycle cycle(long now, SurgeRules rules) {
        long until = left(now);
        for (SurgePhase next = SurgeRules.next(phase); next != SurgePhase.AFTERMATH; next = SurgeRules.next(next)) until += rules.usual(next, surge);
        return new RegionQuery.Cycle(Math.max(0, now - newSince), until);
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

    /** A late wave can skip intervals, so its index alone cannot tell us this. */
    boolean lastWave() {
        return phase == SurgePhase.WAVE && nextWaveAt >= phaseEnd;
    }

    /** The last wave of this surge, from 1. */
    public int wave() {
        return wave;
    }

    /** Surge monsters carried over to later waves, in every region together. */
    public int debt() {
        long sum = 0;
        for (Long2IntOpenHashMap byRegion : debts.values()) for (int n : byRegion.values()) sum += n;
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }

    /** Surge monsters owed in one region ({@code RegionPos.asLong}). */
    public int debt(ResourceKey<Level> dimension, long region) {
        Long2IntOpenHashMap byRegion = debts.get(dimension);
        return byRegion == null ? 0 : byRegion.get(region);
    }

    public void addDebt(ResourceKey<Level> dimension, long region, int monsters) {
        addDebt(dimension, region, monsters, Integer.MAX_VALUE);
    }

    /**
     * Owes {@code monsters} more in a region, up to {@code cap} there in all (the director's cap per region: a region
     * many players pass through does not run up a debt without end).
     */
    public void addDebt(ResourceKey<Level> dimension, long region, int monsters, int cap) {
        if (monsters <= 0) return;
        Long2IntOpenHashMap byRegion = debts.computeIfAbsent(dimension, d -> new Long2IntOpenHashMap());
        int was = byRegion.get(region);
        int now = (int) Math.min(Math.max(0, cap), (long) was + monsters);
        if (now > was) byRegion.put(region, now);
        if (byRegion.isEmpty()) debts.remove(dimension);
        setDirty();
    }

    /** Notes a horde apoc-mobs started for a surge wave, to call back as the ebb ends. */
    public void addHorde(ResourceKey<Level> dimension, UUID horde) {
        hordes.put(horde, dimension);
        setDirty();
    }

    /** The hordes noted since the last call, by id, each with its dimension; the list starts again empty. */
    public Map<UUID, ResourceKey<Level>> takeHordes() {
        Map<UUID, ResourceKey<Level>> taken = new LinkedHashMap<>(hordes);
        if (!hordes.isEmpty()) {
            hordes.clear();
            setDirty();
        }
        return taken;
    }

    /** Pays off up to {@code monsters} of a region's debt (they came, above the budget); returns how many it paid. */
    public int payDebt(ResourceKey<Level> dimension, long region, int monsters) {
        Long2IntOpenHashMap byRegion = debts.get(dimension);
        int owed = byRegion == null ? 0 : byRegion.get(region);
        int paid = Math.max(0, Math.min(monsters, owed));
        if (paid == 0) return 0;
        if (paid == owed) byRegion.remove(region);
        else byRegion.put(region, owed - paid);
        if (byRegion.isEmpty()) debts.remove(dimension);
        setDirty();
        return paid;
    }
}
