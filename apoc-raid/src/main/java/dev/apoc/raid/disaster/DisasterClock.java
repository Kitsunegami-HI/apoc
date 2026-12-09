package dev.apoc.raid.disaster;

import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The server's disaster schedule, kept with the world (the overworld's {@code data/apoc_raid_disasters.dat}): the disaster
 * under way, the one planned for this calm, and which calm was last rolled for. {@link Disasters} runs it.
 */
public final class DisasterClock extends SavedData {
    public static final String ID = "apoc_raid_disasters";
    /** A gap longer than this since the schedule last ran is a pause (it was off): its times move on by the gap. */
    static final long PAUSE_TICKS = 20;
    static final long NO_CALM = Long.MIN_VALUE;

    /** Disasters since the world began. */
    int count;
    @Nullable Storm storm;
    /** The calm last rolled for: the surge's number, or below 0 the schedule's own calms while the surge is off. */
    long rolledFor = NO_CALM;
    @Nullable ResourceLocation plannedKind;
    long plannedAt;
    /** The latest it may begin and still be over in time. */
    long plannedLatest;
    /** While the surge is off: the schedule's own calm, and how many it has had. */
    long ownCalmStart = -1;
    long ownCalmEnd = -1;
    long ownCalms;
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
        c.rolledFor = tag.contains("rolled_for") ? tag.getLong("rolled_for") : NO_CALM;
        c.plannedKind = tag.contains("planned_kind") ? ResourceLocation.tryParse(tag.getString("planned_kind")) : null;
        c.plannedAt = tag.getLong("planned_at");
        c.plannedLatest = tag.getLong("planned_latest");
        c.ownCalmStart = tag.contains("own_calm_start") ? tag.getLong("own_calm_start") : -1;
        c.ownCalmEnd = tag.contains("own_calm_end") ? tag.getLong("own_calm_end") : -1;
        c.ownCalms = tag.getLong("own_calms");
        c.lastSeen = tag.contains("last_seen") ? tag.getLong("last_seen") : -1;
        return c;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("count", count);
        if (storm != null) tag.put("storm", storm.save());
        tag.putLong("rolled_for", rolledFor);
        if (plannedKind != null) tag.putString("planned_kind", plannedKind.toString());
        tag.putLong("planned_at", plannedAt);
        tag.putLong("planned_latest", plannedLatest);
        tag.putLong("own_calm_start", ownCalmStart);
        tag.putLong("own_calm_end", ownCalmEnd);
        tag.putLong("own_calms", ownCalms);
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

    /** The calm last rolled for: the surge's number, or below 0 one of the schedule's own (the surge off). */
    public long rolledFor() {
        return rolledFor;
    }

    /** While the surge is off, when the schedule's own calm ends; negative before it has had one. */
    public long ownCalmEnd() {
        return ownCalmEnd;
    }

    public int count() {
        return count;
    }
}
