package dev.apoc.raid.director;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.extraction.Safehouses;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * The no-spawn zones and the spawn zones admins set with {@code /apoc_raid nospawn} and {@code spawnzone}, kept with the
 * world (in the overworld's saved data, for every dimension). The config's come in through {@link DirectorSettings}; the
 * camp under the ark ({@link Camps#noSpawnAt}), the safehouses ({@link Safehouses#covers}), the undergrounds of some
 * buildings ({@link NoSpawnsUnderground}) and all the rooms of others ({@link NoSpawnsInside}) are no-spawn zones too.
 * Where they overlap, spawn zones win: they name the places in a no-spawn zone where monsters are to come all the same.
 */
public final class SpawnZones extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    /** From before there were spawn zones. */
    private static final String ID = "apoc_raid_no_spawn_zones";
    private static final Codec<List<SpawnZone>> LIST = SpawnZone.CODEC.listOf();

    public enum Kind {
        /** The director spawns nothing in one. */
        NO_SPAWN("nospawn", "zones"),
        /** It may spawn in one, whatever no-spawn zone that lies in. */
        SPAWN("spawnzone", "spawn_zones");

        /** Its command, {@code /apoc_raid <command>}, and what its messages go by in the language files. */
        public final String command;
        private final String tag;

        Kind(String command, String tag) {
            this.command = command;
            this.tag = tag;
        }
    }

    private final Map<Kind, List<SpawnZone>> zones = new EnumMap<>(Kind.class);

    private SpawnZones() {
        for (Kind kind : Kind.values()) zones.put(kind, new ArrayList<>());
    }

    public static SpawnZones of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(SpawnZones::new, SpawnZones::load, null), ID);
    }

    private static SpawnZones load(CompoundTag tag, HolderLookup.Provider registries) {
        SpawnZones data = new SpawnZones();
        for (Kind kind : Kind.values()) {
            if (!tag.contains(kind.tag)) continue;
            LIST.parse(NbtOps.INSTANCE, tag.get(kind.tag))
                    .resultOrPartial(e -> LOG.error("Some {} zones could not be read: {}", kind.command, e))
                    .ifPresent(data.zones.get(kind)::addAll);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        zones.forEach((kind, list) -> LIST.encodeStart(NbtOps.INSTANCE, list).ifSuccess(t -> tag.put(kind.tag, t)));
        return tag;
    }

    public List<SpawnZone> all(Kind kind) {
        return List.copyOf(zones.get(kind));
    }

    /** Adds a zone, replacing one of the same kind and name; returns the one replaced. */
    public Optional<SpawnZone> put(Kind kind, SpawnZone zone) {
        Optional<SpawnZone> old = remove(kind, zone.name());
        zones.get(kind).add(zone);
        setDirty();
        return old;
    }

    public Optional<SpawnZone> remove(Kind kind, String name) {
        List<SpawnZone> list = zones.get(kind);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name().equals(name)) {
                SpawnZone gone = list.remove(i);
                setDirty();
                return Optional.of(gone);
            }
        }
        return Optional.empty();
    }

    /**
     * Whether a no-spawn zone, from the config or the world, covers {@code pos}, or with {@code camp} the camp under the ark,
     * a safehouse, or the underground or a room of a building that is to be quiet there.
     */
    static boolean forbid(ServerLevel level, BlockPos pos, List<SpawnZone> fromConfig, boolean camp) {
        return covers(Kind.NO_SPAWN, level, pos, fromConfig)
                || camp && (Camps.noSpawnAt(level, pos) || Safehouses.covers(level, pos) || NoSpawnsUnderground.covers(level, pos) || NoSpawnsInside.covers(level, pos));
    }

    /** Whether a spawn zone, from the config or the world, covers {@code pos}. */
    static boolean allow(ServerLevel level, BlockPos pos, List<SpawnZone> fromConfig) {
        return covers(Kind.SPAWN, level, pos, fromConfig);
    }

    private static boolean covers(Kind kind, ServerLevel level, BlockPos pos, List<SpawnZone> fromConfig) {
        for (SpawnZone zone : fromConfig) if (zone.covers(level.dimension(), pos)) return true;
        for (SpawnZone zone : of(level.getServer()).zones.get(kind)) if (zone.covers(level.dimension(), pos)) return true;
        return false;
    }

    /** The spawn zones, from the config and the world, some of which lies within {@code reach} blocks of {@code pos} along x and z. */
    static List<SpawnZone> spawnZonesNear(ServerLevel level, BlockPos pos, int reach, List<SpawnZone> fromConfig) {
        List<SpawnZone> near = new ArrayList<>();
        for (SpawnZone zone : fromConfig) if (zone.near(level.dimension(), pos, reach)) near.add(zone);
        for (SpawnZone zone : of(level.getServer()).zones.get(Kind.SPAWN)) if (zone.near(level.dimension(), pos, reach)) near.add(zone);
        return near;
    }
}
