package dev.apoc.raid.corpse;

import dev.apoc.raid.ApocRaid;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Active time for corpses (design doc: "active" time moves only while someone is online; a stop or a night's sleep does
 * not skip it): server ticks with at least one player online, kept with the world.
 *
 * <p>Stand-in: the region state PR (#44) brings the same count as {@code region/WorldClock}. Once that is merged,
 * corpses use it and this class goes.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class ActiveClock extends SavedData {
    private static final String ID = "apoc_raid_corpse_clock";
    private long ticks;

    private ActiveClock() {}

    public static ActiveClock of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ActiveClock::new, ActiveClock::load, null), ID);
    }

    private static ActiveClock load(CompoundTag tag, HolderLookup.Provider registries) {
        ActiveClock clock = new ActiveClock();
        clock.ticks = tag.getLong("ticks");
        return clock;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("ticks", ticks);
        return tag;
    }

    public long ticks() {
        return ticks;
    }

    /** Moves the clock on by {@code n} active ticks (the server's own ticking does this; GameTests jump ahead). */
    public void advance(long n) {
        ticks += n;
        setDirty();
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getPlayerCount() > 0) of(event.getServer()).advance(1);
    }
}
