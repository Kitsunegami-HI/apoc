package dev.apoc.facility.jam;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

/** What jams the doors of a dimension ({@link Jams}), kept with the world. A door is known by the block it goes by. */
final class JamData extends SavedData {
    private static final String ID = "apoc_facility_door_jams";

    /** Each chunk's doors, what jams each, first come first, and until when: a game time, 0 for as long as it holds. */
    private final Map<ChunkPos, Map<BlockPos, Map<ResourceLocation, Long>>> chunks = new HashMap<>();

    static JamData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(JamData::new, JamData::load, null), ID);
    }

    /** Whether no door here is jammed. */
    boolean isEmpty() {
        return chunks.isEmpty();
    }

    Optional<ResourceLocation> by(BlockPos door) {
        Map<BlockPos, Map<ResourceLocation, Long>> doors = chunks.get(new ChunkPos(door));
        Map<ResourceLocation, Long> causes = doors == null ? null : doors.get(door);
        return causes == null ? Optional.empty() : causes.keySet().stream().findFirst();
    }

    /** The doors jammed in {@code chunk}, and what a player is told jams each. */
    Map<BlockPos, ResourceLocation> in(ChunkPos chunk) {
        Map<BlockPos, ResourceLocation> shown = new HashMap<>();
        chunks.getOrDefault(chunk, Map.of()).forEach((door, causes) -> shown.put(door, causes.keySet().iterator().next()));
        return shown;
    }

    void jam(BlockPos door, ResourceLocation cause, long until) {
        chunks.computeIfAbsent(new ChunkPos(door), c -> new HashMap<>()).computeIfAbsent(door.immutable(), d -> new LinkedHashMap<>()).put(cause, until);
        setDirty();
    }

    boolean holds(BlockPos door, ResourceLocation cause) {
        Map<BlockPos, Map<ResourceLocation, Long>> doors = chunks.get(new ChunkPos(door));
        return doors != null && doors.containsKey(door) && doors.get(door).containsKey(cause);
    }

    /** {@code cause}'s time with it is up. Whether it held it. */
    boolean expire(BlockPos door, ResourceLocation cause) {
        if (!holds(door, cause)) return false;
        jam(door, cause, 1);
        return true;
    }

    /** Every door held. */
    List<BlockPos> doors() {
        return chunks.values().stream().flatMap(doors -> doors.keySet().stream()).toList();
    }

    /** Nothing holds it any more. */
    void forget(BlockPos door) {
        ChunkPos chunk = new ChunkPos(door);
        Map<BlockPos, Map<ResourceLocation, Long>> doors = chunks.get(chunk);
        if (doors == null || doors.remove(door) == null) return;
        if (doors.isEmpty()) chunks.remove(chunk);
        setDirty();
    }

    /** Whether {@code cause} held it. */
    boolean free(BlockPos door, ResourceLocation cause) {
        ChunkPos chunk = new ChunkPos(door);
        Map<BlockPos, Map<ResourceLocation, Long>> doors = chunks.get(chunk);
        Map<ResourceLocation, Long> causes = doors == null ? null : doors.get(door);
        if (causes == null || causes.remove(cause) == null) return false;
        if (causes.isEmpty()) doors.remove(door);
        if (doors.isEmpty()) chunks.remove(chunk);
        setDirty();
        return true;
    }

    /** A door, and what holds it. */
    record Held(BlockPos door, ResourceLocation cause) {}

    /** Those whose time is up at {@code now}. */
    List<Held> over(long now) {
        return chunks.values().stream().flatMap(doors -> doors.entrySet().stream()).flatMap(d -> d.getValue().entrySet().stream()
                .filter(c -> c.getValue() != 0 && c.getValue() <= now).map(c -> new Held(d.getKey(), c.getKey()))).toList();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        chunks.values().forEach(doors -> doors.forEach((door, causes) -> causes.forEach((cause, until) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("door", door.asLong());
            t.putString("cause", cause.toString());
            t.putLong("until", until);
            list.add(t);
        })));
        tag.put("jams", list);
        return tag;
    }

    static JamData load(CompoundTag tag, HolderLookup.Provider registries) {
        JamData data = new JamData();
        for (Tag each : tag.getList("jams", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) each;
            ResourceLocation cause = ResourceLocation.tryParse(t.getString("cause"));
            if (cause != null) data.jam(BlockPos.of(t.getLong("door")), cause, t.getLong("until"));
        }
        return data;
    }
}
