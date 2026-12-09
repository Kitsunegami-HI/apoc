package dev.apoc.raid.disaster;

import dev.apoc.raid.surge.Surges;
import java.util.Optional;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The server's disaster schedule, kept with the world (the overworld's {@code data/apoc_raid_disasters.dat}): the disaster
 * under way, the one planned for this calm, and which calms were rolled for. {@link Disasters} runs it.
 *
 * <p>Each calm rolls once. A calm is the surge clock's; while the surge is switched off the schedule keeps calms of its
 * own, and the first of them goes on with what was left of the surge calm under way (its end, and whether it was rolled
 * for), so switching the surge off and on never rolls one calm twice.
 */
public final class DisasterClock extends SavedData {
    public static final String ID = "apoc_raid_disasters";
    /** A gap longer than this since the schedule last ran is a pause (it was off): its times move on by the gap. */
    static final long PAUSE_TICKS = 20;
    static final long NO_CALM = Long.MIN_VALUE;

    /** Disasters since the world began. */
    int count;
    @Nullable Storm storm;
    @Nullable ResourceLocation plannedKind;
    long plannedAt;
    /** The latest it may begin and still be over in time. */
    long plannedLatest;
    /** The number of the surge calm last rolled for. */
    long surgeCalmRolled = NO_CALM;
    /** The surge calm the schedule last saw (its number, start and end), while the surge was on; NO_CALM if none. */
    long lastSurgeCalm = NO_CALM;
    long lastSurgeCalmStart;
    long lastSurgeCalmEnd;
    /** Whether the schedule kept its own calms when it last ran (the surge was off). */
    boolean onOwn;
    /** While the surge is off: the schedule's own calm, how many it has had, and whether this one was rolled for. */
    long ownCalmStart = -1;
    long ownCalmEnd = -1;
    long ownCalms;
    boolean ownRolled;
    /** The surge calm the schedule's own calm goes on with; NO_CALM if it is a calm of its own. */
    long ownContinues = NO_CALM;
    long lastSeen = -1;

    public DisasterClock() {}

    public static SavedData.Factory<DisasterClock> factory() {
        return new SavedData.Factory<>(DisasterClock::new, DisasterClock::load, null);
    }

    static DisasterClock of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), ID);
    }

    public static DisasterClock load(CompoundTag tag, HolderLookup.Provider registries) {
        DisasterClock c = new DisasterClock();
        c.count = tag.getInt("count");
        c.storm = tag.contains("storm") ? Storm.load(tag.getCompound("storm")) : null;
        c.plannedKind = tag.contains("planned_kind") ? ResourceLocation.tryParse(tag.getString("planned_kind")) : null;
        c.plannedAt = tag.getLong("planned_at");
        c.plannedLatest = tag.getLong("planned_latest");
        c.surgeCalmRolled = tag.contains("surge_calm_rolled") ? tag.getLong("surge_calm_rolled") : NO_CALM;
        c.lastSurgeCalm = tag.contains("last_surge_calm") ? tag.getLong("last_surge_calm") : NO_CALM;
        c.lastSurgeCalmStart = tag.getLong("last_surge_calm_start");
        c.lastSurgeCalmEnd = tag.getLong("last_surge_calm_end");
        // The first saves did not keep this: a calm of its own was under way if they kept one.
        c.onOwn = tag.contains("on_own") ? tag.getBoolean("on_own") : tag.getLong("own_calm_end") >= 0 && tag.contains("own_calm_end");
        c.ownCalmStart = tag.contains("own_calm_start") ? tag.getLong("own_calm_start") : -1;
        c.ownCalmEnd = tag.contains("own_calm_end") ? tag.getLong("own_calm_end") : -1;
        c.ownCalms = tag.getLong("own_calms");
        c.ownRolled = tag.getBoolean("own_rolled");
        c.ownContinues = tag.contains("own_continues") ? tag.getLong("own_continues") : NO_CALM;
        // The first saves kept one number for both kinds of calm.
        if (tag.contains("rolled_for")) {
            long rolled = tag.getLong("rolled_for");
            if (rolled >= 0) c.surgeCalmRolled = rolled;
            else if (rolled != NO_CALM && -rolled == c.ownCalms) c.ownRolled = true;
        }
        c.lastSeen = tag.contains("last_seen") ? tag.getLong("last_seen") : -1;
        return c;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("count", count);
        if (storm != null) tag.put("storm", storm.save());
        if (plannedKind != null) tag.putString("planned_kind", plannedKind.toString());
        tag.putLong("planned_at", plannedAt);
        tag.putLong("planned_latest", plannedLatest);
        tag.putLong("surge_calm_rolled", surgeCalmRolled);
        tag.putLong("last_surge_calm", lastSurgeCalm);
        tag.putLong("last_surge_calm_start", lastSurgeCalmStart);
        tag.putLong("last_surge_calm_end", lastSurgeCalmEnd);
        tag.putBoolean("on_own", onOwn);
        tag.putLong("own_calm_start", ownCalmStart);
        tag.putLong("own_calm_end", ownCalmEnd);
        tag.putLong("own_calms", ownCalms);
        tag.putBoolean("own_rolled", ownRolled);
        tag.putLong("own_continues", ownContinues);
        tag.putLong("last_seen", lastSeen);
        return tag;
    }

    /** Moves every time it holds past a pause: it last ran {@link #PAUSE_TICKS} or more ago (it was off). */
    void resume(long now) {
        if (lastSeen >= 0) {
            long gap = now - lastSeen;
            if (gap >= PAUSE_TICKS) {
                if (storm != null) storm.shift(gap);
                if (plannedKind != null) {
                    plannedAt += gap;
                    plannedLatest += gap;
                }
                if (ownCalmEnd >= 0) {
                    ownCalmStart += gap;
                    ownCalmEnd += gap;
                }
            }
        }
        lastSeen = now;
        setDirty(); // lastSeen goes with the world's active time, or a restart would read as a pause
    }

    /**
     * One calm, and whether it was rolled for.
     *
     * @param start when it began, in active ticks
     * @param end   when it ends: the next surge's warning (or the schedule's next calm)
     */
    public record Calm(long start, long end, boolean rolled) {}

    /**
     * The calm the schedule stands in at {@code now}; empty while a surge is on.
     *
     * @param surgeOn    whether the surge clock runs
     * @param surgeCalm  its calm, if it stands in one
     * @param calmLength the length of a new calm of the schedule's own (drawn as the surge's are)
     * @param notBefore  a new calm of its own begins no earlier than this (the disaster under way is over then)
     */
    public Optional<Calm> calm(long now, boolean surgeOn, Optional<Surges.Calm> surgeCalm, LongSupplier calmLength, long notBefore) {
        if (surgeOn) {
            if (onOwn) {
                onOwn = false;
                setDirty();
                // Back from the schedule's own calms: what one of them planned belongs to no surge calm, unless that own calm
                // went on with the surge calm the clock stands in again (then it was that calm's roll).
                if (plannedKind != null && (surgeCalm.isEmpty() || ownContinues != surgeCalm.get().number())) dropPlan();
            }
            if (surgeCalm.isEmpty()) {
                lastSurgeCalm = NO_CALM;
                return Optional.empty();
            }
            Surges.Calm k = surgeCalm.get();
            lastSurgeCalm = k.number();
            lastSurgeCalmStart = k.start();
            lastSurgeCalmEnd = k.end();
            return Optional.of(new Calm(k.start(), k.end(), surgeCalmRolled == k.number()));
        }
        if (!onOwn) {
            onOwn = true;
            setDirty();
            if (lastSurgeCalm != NO_CALM && lastSurgeCalmEnd > now) {
                // The surge calm under way goes on as the schedule's own, with what was left of it.
                ownCalms++;
                ownCalmStart = lastSurgeCalmStart;
                ownCalmEnd = lastSurgeCalmEnd;
                ownContinues = lastSurgeCalm;
                ownRolled = surgeCalmRolled == lastSurgeCalm;
                return Optional.of(new Calm(ownCalmStart, ownCalmEnd, ownRolled));
            }
            ownCalmEnd = -1; // a new one, below
        }
        if (ownCalmEnd < 0 || now >= ownCalmEnd) {
            boolean chained = ownCalmEnd >= 0 && now - ownCalmEnd < PAUSE_TICKS;
            ownCalms++;
            ownCalmStart = chained ? ownCalmEnd : Math.max(now, notBefore);
            ownCalmEnd = ownCalmStart + Math.max(1, calmLength.getAsLong());
            ownContinues = NO_CALM;
            ownRolled = false;
            setDirty();
        }
        return Optional.of(new Calm(ownCalmStart, ownCalmEnd, ownRolled));
    }

    /** The calm {@link #calm} last gave has been rolled for: the surge's, or the schedule's own (and the surge calm it goes on with). */
    void markRolled() {
        if (onOwn) {
            ownRolled = true;
            if (ownContinues != NO_CALM) surgeCalmRolled = ownContinues;
        } else if (lastSurgeCalm != NO_CALM) {
            surgeCalmRolled = lastSurgeCalm;
        }
        setDirty();
    }

    void dropPlan() {
        if (plannedKind == null) return;
        plannedKind = null;
        setDirty();
    }

    public @Nullable Storm storm() {
        return storm;
    }

    public @Nullable ResourceLocation plannedKind() {
        return plannedKind;
    }

    public long plannedAt() {
        return plannedAt;
    }

    public long plannedLatest() {
        return plannedLatest;
    }

    /** The number of the surge calm last rolled for; {@link Long#MIN_VALUE} if none. */
    public long surgeCalmRolled() {
        return surgeCalmRolled;
    }

    /** Whether the schedule keeps its own calms (the surge is off). */
    public boolean onOwn() {
        return onOwn;
    }

    /** Whether the schedule's own calm under way was rolled for. */
    public boolean ownRolled() {
        return ownRolled;
    }

    /** While the surge is off, when the schedule's own calm ends; negative before it has had one. */
    public long ownCalmEnd() {
        return ownCalmEnd;
    }

    public int count() {
        return count;
    }
}
