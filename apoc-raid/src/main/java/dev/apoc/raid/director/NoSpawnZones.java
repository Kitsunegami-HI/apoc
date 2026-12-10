package dev.apoc.raid.director;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.extraction.Safehouses;
import java.util.ArrayList;
import java.util.List;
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
 * The no-spawn zones admins set with {@code /apoc_raid nospawn}, kept with the world (in the overworld's saved data, for
 * every dimension). The config's zones come in through {@link DirectorSettings#noSpawnZones()}; the camp under the ark
 * ({@link Camps#noSpawnAt}) and the safehouses ({@link Safehouses#noSpawnAt}) are some too.
 */
public final class NoSpawnZones extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_raid_no_spawn_zones";
    private static final Codec<List<NoSpawnZone>> LIST = NoSpawnZone.CODEC.listOf();

    private final List<NoSpawnZone> zones = new ArrayList<>();

    private NoSpawnZones() {}

    public static NoSpawnZones of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(NoSpawnZones::new, NoSpawnZones::load, null), ID);
    }

    private static NoSpawnZones load(CompoundTag tag, HolderLookup.Provider registries) {
        NoSpawnZones data = new NoSpawnZones();
        LIST.parse(NbtOps.INSTANCE, tag.get("zones"))
                .resultOrPartial(e -> LOG.error("Some no-spawn zones could not be read: {}", e))
                .ifPresent(data.zones::addAll);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        LIST.encodeStart(NbtOps.INSTANCE, zones).ifSuccess(t -> tag.put("zones", t));
        return tag;
    }

    public List<NoSpawnZone> all() {
        return List.copyOf(zones);
    }

    /** Adds a zone, replacing one of the same name; returns the one replaced. */
    public Optional<NoSpawnZone> put(NoSpawnZone zone) {
        Optional<NoSpawnZone> old = remove(zone.name());
        zones.add(zone);
        setDirty();
        return old;
    }

    public Optional<NoSpawnZone> remove(String name) {
        for (int i = 0; i < zones.size(); i++) {
            if (zones.get(i).name().equals(name)) {
                NoSpawnZone gone = zones.remove(i);
                setDirty();
                return Optional.of(gone);
            }
        }
        return Optional.empty();
    }

    /** Whether a zone, from the config or the world, or the camp under the ark or a safehouse, covers {@code pos}. */
    public static boolean covers(ServerLevel level, BlockPos pos, List<NoSpawnZone> fromConfig) {
        return covers(level, pos, fromConfig, true);
    }

    /** The same; the camp and the safehouses count only with {@code camp}. */
    public static boolean covers(ServerLevel level, BlockPos pos, List<NoSpawnZone> fromConfig, boolean camp) {
        for (NoSpawnZone zone : fromConfig) if (zone.covers(level.dimension(), pos)) return true;
        for (NoSpawnZone zone : of(level.getServer()).zones) if (zone.covers(level.dimension(), pos)) return true;
        return camp && (Camps.noSpawnAt(level, pos) || Safehouses.noSpawnAt(level, pos));
    }
}
