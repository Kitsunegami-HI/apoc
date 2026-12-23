package dev.apoc.city.lost;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.setup.CustomRegistries;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.City;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;
import mcjty.lostcities.worldgen.lost.cityassets.CityStyle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

/**
 * What is town land, for The Lost Cities and for our own service alike: the one place both go by ({@code CityMixin}). Of
 * each level it keeps, for as long as The Lost Cities keeps the level's own things, where the towns' centres are and how
 * strongly each chunk asked about is town. The Lost Cities works that out anew each time it is asked, from every chunk a
 * centre could reach it from, and it does change its mind: it flattens the ground round a town in the same table of
 * heights it goes by, after which a chunk too high or low for a town may no longer be. Kept, a chunk is the same all its life.
 */
public final class Land {
    /** Of each level's things that keep one ({@code DefaultDimensionInfoMixin}). */
    public interface Keeper {
        Land apoc_city$land();
    }

    /** A town, as its centre: a chunk, and how far it reaches in blocks. */
    public record Centre(int x, int z, float radius) {
        /** How strongly it reaches this chunk: 1 at its centre, 0 at its edge and past it. */
        public float reach(int chunkX, int chunkZ) {
            double dx = (chunkX - x) * 16.0, dz = (chunkZ - z) * 16.0, away = dx * dx + dz * dz;
            return away >= (double) radius * radius ? 0 : (float) ((radius - Math.sqrt(away)) / radius);
        }
    }

    private static final int CELL = 16;
    /** Chunks a table holds at most: then it begins anew. */
    static final int KEPT = 1 << 20;

    private final Map<Long, List<Centre>> centres = new ConcurrentHashMap<>();
    /** The building picked for each lot asked about ({@link Lots}). */
    final Map<Long, String> lots = new ConcurrentHashMap<>();
    /** How high each chunk asked about lies, in levels: the land as The Lost Cities found it first, without its bumps, and the streets ({@link Levels}). */
    final Levels.Kept heights = new Levels.Kept(), smooth = new Levels.Kept(), streets = new Levels.Kept();
    /** The parts there are to stand before what is no house, by the beginning of their names ({@link Frontage}). */
    final Map<String, List<String>> fronts = new ConcurrentHashMap<>();
    private final Long2FloatOpenHashMap factors = new Long2FloatOpenHashMap();
    private volatile Boolean predefined;

    public Land() {
        factors.defaultReturnValue(Float.NaN);
    }

    /** How strongly the chunk is town: 0 where none may be, else what The Lost Cities makes of it. */
    public static float factor(ChunkCoord chunk, IDimensionInfo of, LostCityProfile profile, Supplier<Float> original) {
        if (KeepOff.here(of.getSeed(), chunk.chunkX(), chunk.chunkZ())) return 0;
        Land land = of instanceof Keeper keeper && profile == of.getProfile() ? keeper.apoc_city$land() : null;
        return land == null ? original.get() : land.kept(chunk, of, profile, original);
    }

    private float kept(ChunkCoord chunk, IDimensionInfo of, LostCityProfile profile, Supplier<Float> original) {
        long key = ChunkPos.asLong(chunk.chunkX(), chunk.chunkZ());
        synchronized (factors) {
            float known = factors.get(key);
            if (!Float.isNaN(known)) return known;
        }
        // Nothing reaches most chunks, which its table of centres tells without a look at each chunk round them.
        float factor = profile.CITY_CHANCE >= 0 && !predefined(of) && reaching(of, chunk.chunkX(), chunk.chunkZ()).isEmpty() ? 0 : original.get();
        synchronized (factors) {
            if (factors.size() >= KEPT) factors.clear();
            float first = factors.putIfAbsent(key, factor);
            return Float.isNaN(first) ? factor : first;
        }
    }

    /** Whether the world's data puts a town, a building or a street at a place of its own. */
    private boolean predefined(IDimensionInfo of) {
        Boolean known = predefined;
        if (known == null) predefined = known = of.getWorld() != null && of.getWorld().registryAccess().registryOrThrow(CustomRegistries.PREDEFINEDCITIES_REGISTRY_KEY).size() > 0;
        return known;
    }

    /** The towns that reach the chunk. */
    public static List<Centre> reaching(IDimensionInfo of, int x, int z) {
        int reach = (of.getProfile().CITY_MAXRADIUS + 15) / 16;
        List<Centre> found = new ArrayList<>(2);
        for (Centre c : centres(of, x - reach, z - reach, x + reach, z + reach)) if (c.reach(x, z) > 0) found.add(c);
        return found;
    }

    /** The town the chunk is of, if it is town land at all: the one that reaches it most strongly. */
    @Nullable
    public static Centre strongest(IDimensionInfo of, int x, int z) {
        Centre best = null;
        for (Centre c : reaching(of, x, z)) if (best == null || c.reach(x, z) > best.reach(x, z)) best = c;
        return best;
    }

    /** Every centre in the square, whether any of it is land or not. */
    public static List<Centre> centres(IDimensionInfo of, int minX, int minZ, int maxX, int maxZ) {
        Land land = of instanceof Keeper keeper ? keeper.apoc_city$land() : null;
        List<Centre> found = new ArrayList<>();
        for (int cx = Math.floorDiv(minX, CELL); cx <= Math.floorDiv(maxX, CELL); cx++) {
            for (int cz = Math.floorDiv(minZ, CELL); cz <= Math.floorDiv(maxZ, CELL); cz++) {
                List<Centre> cell = land == null ? null : land.centres.get(ChunkPos.asLong(cx, cz));
                if (cell == null) {
                    cell = search(of, cx * CELL, cz * CELL);
                    if (land != null) land.centres.put(ChunkPos.asLong(cx, cz), cell);
                }
                for (Centre c : cell) if (c.x() >= minX && c.x() <= maxX && c.z() >= minZ && c.z() <= maxZ) found.add(c);
            }
        }
        return found;
    }

    private static List<Centre> search(IDimensionInfo of, int minX, int minZ) {
        List<Centre> found = new ArrayList<>(1);
        for (int x = minX; x < minX + CELL; x++) {
            for (int z = minZ; z < minZ + CELL; z++) {
                ChunkCoord at = new ChunkCoord(of.getType(), x, z);
                if (City.isCityCenter(at, of)) found.add(new Centre(x, z, City.getCityRadius(at, of)));
            }
        }
        return List.copyOf(found);
    }

    /**
     * The style of a chunk of a town: its town's. Where the town reaches less than {@code cityStyleThreshold} it is the
     * ring's, called as the town's with {@code _ring} after it, or the profile's other one if there is none of that name;
     * and in the middle, where it is as near to 1, the core's: {@code _core}, if there is one. The Lost Cities throws for
     * each chunk by itself. Out of town, as it does.
     */
    public static CityStyle style(ChunkCoord chunk, IDimensionInfo of, LostCityProfile profile, Supplier<CityStyle> original) {
        Centre town = profile.CITY_CHANCE < 0 ? null : strongest(of, chunk.chunkX(), chunk.chunkZ());
        if (town == null) return original.get();
        String style = City.getCityStyleForCityCenter(new ChunkCoord(of.getType(), town.x(), town.z()), of);
        float reach = town.reach(chunk.chunkX(), chunk.chunkZ()), ring = profile.CITY_STYLE_THRESHOLD;
        if (reach < ring) style = known(of, style + "_ring", profile.CITY_STYLE_ALTERNATIVE);
        else if (ring > 0 && reach > 1 - ring) style = known(of, style + "_core", style);
        return AssetRegistries.CITYSTYLES.get(of.getWorld(), style);
    }

    private static String known(IDimensionInfo of, String style, String without) {
        ResourceLocation id = style.contains(":") ? ResourceLocation.tryParse(style) : null;
        return id != null && of.getWorld().registryAccess().registryOrThrow(CustomRegistries.CITYSTYLES_REGISTRY_KEY).containsKey(id) ? style : without;
    }
}
