package dev.apoc.raid.region;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.RegionPos;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * The regions of one dimension that have a state ({@link RegionState}), kept with that dimension's saved data
 * ({@code data/apoc_raid_regions.dat}). A region nobody has been to and nothing has touched has no entry: it is at its
 * base. Entries are only read or replaced, never ticked. Reads may come from any thread; writes from the server thread.
 */
public final class RegionStore extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String ID = "apoc_raid_regions";

    private record Entry(int x, int z, RegionState state) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("x").forGetter(Entry::x),
                Codec.INT.fieldOf("z").forGetter(Entry::z),
                RegionState.MAP_CODEC.forGetter(Entry::state)
        ).apply(i, Entry::new));
    }

    private static final Codec<List<Entry>> LIST = Entry.CODEC.listOf();

    private record Pin(int x, int z, ResourceLocation profile) {
        static final Codec<Pin> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("x").forGetter(Pin::x),
                Codec.INT.fieldOf("z").forGetter(Pin::z),
                ResourceLocation.CODEC.fieldOf("profile").forGetter(Pin::profile)
        ).apply(i, Pin::new));
    }

    private static final Codec<List<Pin>> PINS = Pin.CODEC.listOf();

    private final Long2ObjectMap<RegionState> states = new Long2ObjectOpenHashMap<>();
    /** The regions marked occupied, for finding those that people left. */
    private final LongSet occupied = new LongOpenHashSet();
    /** Profiles admins pinned to regions by hand ({@code /apoc_raid region profile}). */
    private final Long2ObjectMap<ResourceLocation> pins = new Long2ObjectOpenHashMap<>();

    public RegionStore() {}

    public static SavedData.Factory<RegionStore> factory() {
        return new SavedData.Factory<>(RegionStore::new, RegionStore::load, null);
    }

    static RegionStore of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(factory(), ID);
    }

    public static RegionStore load(CompoundTag tag, HolderLookup.Provider registries) {
        RegionStore store = new RegionStore();
        LIST.parse(NbtOps.INSTANCE, tag.get("regions"))
                .resultOrPartial(e -> LOG.error("Some region states could not be read: {}", e))
                .ifPresent(entries -> entries.forEach(e -> store.putQuietly(new RegionPos(e.x(), e.z()).asLong(), e.state())));
        if (tag.contains("pins")) {
            PINS.parse(NbtOps.INSTANCE, tag.get("pins"))
                    .resultOrPartial(e -> LOG.error("Some pinned region profiles could not be read: {}", e))
                    .ifPresent(pins -> pins.forEach(p -> store.pins.put(new RegionPos(p.x(), p.z()).asLong(), p.profile())));
        }
        return store;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        // Each region on its own: one that cannot be written (it should never happen) is left out and logged, and the
        // others are still kept.
        ListTag list = new ListTag();
        for (Long2ObjectMap.Entry<RegionState> e : states.long2ObjectEntrySet()) {
            RegionPos pos = RegionPos.fromLong(e.getLongKey());
            Entry.CODEC.encodeStart(NbtOps.INSTANCE, new Entry(pos.x(), pos.z(), e.getValue()))
                    .resultOrPartial(error -> LOG.error("Region {} could not be saved and is left out: {}", pos, error))
                    .ifPresent(list::add);
        }
        tag.put("regions", list);
        if (!pins.isEmpty()) {
            ListTag pinned = new ListTag();
            for (Long2ObjectMap.Entry<ResourceLocation> e : pins.long2ObjectEntrySet()) {
                RegionPos pos = RegionPos.fromLong(e.getLongKey());
                Pin.CODEC.encodeStart(NbtOps.INSTANCE, new Pin(pos.x(), pos.z(), e.getValue()))
                        .resultOrPartial(error -> LOG.error("The profile pinned to region {} could not be saved: {}", pos, error))
                        .ifPresent(pinned::add);
            }
            tag.put("pins", pinned);
        }
        return tag;
    }

    /** The region as last settled, or null if it has no state. */
    public synchronized @Nullable RegionState get(RegionPos region) {
        return states.get(region.asLong());
    }

    /** Replaces the region's state ({@link RegionState#fresh} first if it has none) with what {@code change} makes of it. */
    public synchronized RegionState update(RegionPos region, long now, float baseMiasma, UnaryOperator<RegionState> change) {
        long key = region.asLong();
        RegionState was = states.get(key);
        RegionState next = change.apply(was != null ? was : RegionState.fresh(now, baseMiasma));
        putQuietly(key, next);
        setDirty();
        return next;
    }

    /**
     * Marks the regions in {@code present} occupied and every other region that was occupied empty, each settled at
     * {@code now} first, so the time before counts the way it was.
     */
    public synchronized void updateOccupancy(LongSet present, long now, RegionRules rules, BaseMiasma base) {
        for (long key : new LongOpenHashSet(occupied)) {
            if (present.contains(key)) continue;
            RegionPos region = RegionPos.fromLong(key);
            update(region, now, base.of(region), s -> s.withOccupied(false, now, rules, base.of(region)));
        }
        for (long key : present) {
            if (occupied.contains(key)) continue;
            RegionPos region = RegionPos.fromLong(key);
            update(region, now, base.of(region), s -> s.withOccupied(true, now, rules, base.of(region)));
        }
    }

    /**
     * The ark is over {@code ark} now, and nowhere else: every other region marked with it lets go, whichever those were
     * (after a restart that is not known: it may have moved just before, or apoc-ark may be gone). Each is settled at
     * {@code now} first.
     */
    public synchronized void setArkAnchors(Set<RegionPos> ark, long now, RegionRules rules, BaseMiasma base) {
        Set<RegionPos> marked = new HashSet<>(ark);
        for (Long2ObjectMap.Entry<RegionState> e : states.long2ObjectEntrySet()) {
            if (e.getValue().arkAnchored()) marked.add(RegionPos.fromLong(e.getLongKey()));
        }
        for (RegionPos region : marked) {
            update(region, now, base.of(region), s -> s.withArkAnchored(ark.contains(region), now, rules, base.of(region)));
        }
    }

    /** The regions currently marked occupied. */
    public synchronized LongSet occupied() {
        return new LongOpenHashSet(occupied);
    }

    /** The profile pinned to the region by hand, if any. */
    public synchronized Optional<ResourceLocation> pin(RegionPos region) {
        return Optional.ofNullable(pins.get(region.asLong()));
    }

    /** Pins a profile to the region, or with empty takes the pin away; returns the one it had. */
    public synchronized Optional<ResourceLocation> setPin(RegionPos region, Optional<ResourceLocation> profile) {
        ResourceLocation was = profile.isPresent() ? pins.put(region.asLong(), profile.get()) : pins.remove(region.asLong());
        setDirty();
        return Optional.ofNullable(was);
    }

    public synchronized int size() {
        return states.size();
    }

    private void putQuietly(long key, RegionState state) {
        states.put(key, state);
        if (state.occupied()) occupied.add(key);
        else occupied.remove(key);
    }

    /** A region's base miasma, which an empty region drifts back to. */
    @FunctionalInterface
    public interface BaseMiasma {
        BaseMiasma NONE = region -> 0;

        float of(RegionPos region);
    }
}
