package dev.apoc.raid.extraction;

import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The pickup beacons the server has seen in one dimension, kept with it and indexed by region, so they count in
 * unloaded chunks and nothing scans for them: each adds itself as it is placed or its chunk loads, and goes when broken.
 */
public final class PickupBeacons extends SavedData {
    private static final String ID = "apoc_raid_pickup_beacons";

    /** Each beacon, and whether it is a safehouse's. */
    private final Map<BlockPos, Boolean> beacons = new LinkedHashMap<>();
    private final Map<Long, List<BlockPos>> byRegion = new HashMap<>();

    PickupBeacons() {}

    public static PickupBeacons of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(PickupBeacons::new, PickupBeacons::load, null), ID);
    }

    static PickupBeacons load(CompoundTag tag, HolderLookup.Provider registries) {
        PickupBeacons data = new PickupBeacons();
        for (long at : tag.getLongArray("beacons")) data.index(BlockPos.of(at), false);
        for (long at : tag.getLongArray("safehouse_beacons")) data.index(BlockPos.of(at), true);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("beacons", beacons.keySet().stream().filter(at -> !beacons.get(at)).mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("safehouse_beacons", beacons.keySet().stream().filter(beacons::get).mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    private void index(BlockPos at, boolean safehouse) {
        if (beacons.put(at, safehouse) == null) byRegion.computeIfAbsent(RegionPos.of(at).asLong(), k -> new ArrayList<>()).add(at);
    }

    /** There is a beacon at {@code at}; {@code safehouse} if it is a safehouse's. */
    void put(BlockPos at, boolean safehouse) {
        Boolean was = beacons.get(at);
        if (was != null && was == safehouse) return;
        index(at.immutable(), safehouse);
        setDirty();
    }

    void remove(BlockPos at) {
        if (beacons.remove(at) == null) return;
        List<BlockPos> inRegion = byRegion.get(RegionPos.of(at).asLong());
        if (inRegion != null) inRegion.remove(at);
        setDirty();
    }

    /** Every beacon, whether or not it works. */
    public List<BlockPos> all() {
        return List.copyOf(beacons.keySet());
    }

    /** The beacons of the regions {@code reach} blocks round {@code pos} reach into. */
    List<BlockPos> around(BlockPos pos, int reach) {
        RegionPos low = RegionPos.of(pos.offset(-reach, 0, -reach));
        RegionPos high = RegionPos.of(pos.offset(reach, 0, reach));
        List<BlockPos> out = new ArrayList<>();
        for (int x = low.x(); x <= high.x(); x++) {
            for (int z = low.z(); z <= high.z(); z++) out.addAll(byRegion.getOrDefault(new RegionPos(x, z).asLong(), List.of()));
        }
        return out;
    }

    /** Whether one stands within {@code reach} blocks of {@code pos} along each side, at any height. */
    boolean anyNear(BlockPos pos, int reach) {
        Predicate<BlockPos> near = at -> Math.abs(at.getX() - pos.getX()) <= reach && Math.abs(at.getZ() - pos.getZ()) <= reach;
        return around(pos, reach).stream().anyMatch(near);
    }

    /** Whether there is a beacon at {@code at} that works now: a safehouse's only in a safehouse that is on. */
    boolean works(ServerLevel level, BlockPos at) {
        Boolean safehouse = beacons.get(at);
        return safehouse != null && (!safehouse || Safehouses.covers(level, at));
    }
}
