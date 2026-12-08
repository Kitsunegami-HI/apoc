package dev.apoc.raid.region;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The world's active time: server ticks with at least one player online, kept with the world (the overworld's
 * {@code data/apoc_raid_world_clock.dat}). Region state counts by it, so neither a stopped server nor a night slept
 * through skips anything. Also the server-wide part of every region's epoch: the surges that have ended.
 */
public final class WorldClock extends SavedData {
    public static final String ID = "apoc_raid_world_clock";

    private long activeTicks;
    private long surgeEpochs;

    public WorldClock() {}

    public static SavedData.Factory<WorldClock> factory() {
        return new SavedData.Factory<>(WorldClock::new, WorldClock::load, null);
    }

    static WorldClock of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), ID);
    }

    public static WorldClock load(CompoundTag tag, HolderLookup.Provider registries) {
        WorldClock clock = new WorldClock();
        clock.activeTicks = tag.getLong("active_ticks");
        clock.surgeEpochs = tag.getLong("surge_epochs");
        return clock;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("active_ticks", activeTicks);
        tag.putLong("surge_epochs", surgeEpochs);
        return tag;
    }

    /** Active ticks so far. */
    public long activeTicks() {
        return activeTicks;
    }

    /** One server tick: active time moves on only if anyone is online. */
    public void tick(boolean anyoneOnline) {
        if (!anyoneOnline) return;
        activeTicks++;
        setDirty();
    }

    /** How many times every region's epoch has ticked over together, at the end of a surge. */
    public long surgeEpochs() {
        return surgeEpochs;
    }

    /** A surge has ended: every region's epoch ticks over. */
    public void endSurge() {
        surgeEpochs++;
        setDirty();
    }
}
