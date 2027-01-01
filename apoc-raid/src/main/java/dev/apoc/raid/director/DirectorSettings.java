package dev.apoc.raid.director;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * The director's numbers and switches. The running director reads them from the server config
 * ({@code RaidConfig.director()}); GameTests pass their own.
 *
 * @param minInterval              fewest ticks between two looks at one cluster
 * @param maxInterval              most ticks between two looks at one cluster
 * @param clusterRadius            players this close (chained) share a cluster
 * @param minDistance              no spawn closer than this to any player
 * @param maxDistance              no spawn farther than this from the cluster player it is placed around
 * @param perPlayerDay             monsters wanted around each active player by day
 * @param perPlayerNight           the same by night
 * @param maxSpawnsPerEvaluation   spawns per look at most
 * @param capPerPlayer             director monsters near a cluster, per player in it
 * @param capPerRegion             director monsters in one region
 * @param capServer                director monsters on the server
 * @param reclaimDistance          idle director monsters farther than this from every player are removed
 * @param idleMillis               a player idle this long counts as 0.3 of a player
 * @param spawnAttempts            spots tried per spawn before giving up until the next look
 * @param lightRules               monsters only where block light is at most the dimension's limit for monsters
 * @param enabled                  the director's main switch
 * @param dimensions               the dimensions it spawns in
 * @param noSpawnZones             places it never spawns in, from the config (the command's are kept with the world)
 * @param respectSafeZones         no spawns in {@code RegionQuery}'s safe zones
 * @param enclosedCheck            no spawns in players' buildings: shut-in spaces mostly walled by players (see {@code Director.enclosure})
 * @param enclosedMaxCells         a space reaching this many open cells without sky counts as open
 * @param enclosedCellsPerLook     cells the shut-in check may visit per look at a cluster, all spots together
 * @param enclosedPlayerShare      a shut-in space is a player's building when at least this share of its walls were placed by players
 * @param spawnZones               places it may spawn in whatever no-spawn zone they lie in, from the config (likewise)
 */
public record DirectorSettings(int minInterval, int maxInterval, double clusterRadius, double minDistance, double maxDistance,
                               double perPlayerDay, double perPlayerNight, int maxSpawnsPerEvaluation, int capPerPlayer,
                               int capPerRegion, int capServer, double reclaimDistance, long idleMillis, int spawnAttempts,
                               boolean lightRules, boolean enabled, List<ResourceLocation> dimensions, List<SpawnZone> noSpawnZones,
                               boolean respectSafeZones, boolean enclosedCheck, int enclosedMaxCells, int enclosedCellsPerLook,
                               double enclosedPlayerShare, List<SpawnZone> spawnZones) {
    /** The design doc's numbers (apoc-raid, spawn director and gate). */
    public static final DirectorSettings DEFAULT = new DirectorSettings(20, 40, 64, 24, 64, 3, 8, 4, 30, 60, 300, 96,
            5 * 60_000L, 12, false, true, List.of(ResourceLocation.withDefaultNamespace("overworld")), List.of(), true, true, 512, 4096, 0.3);

    /** No spawn zones. */
    public DirectorSettings(int minInterval, int maxInterval, double clusterRadius, double minDistance, double maxDistance,
                            double perPlayerDay, double perPlayerNight, int maxSpawnsPerEvaluation, int capPerPlayer,
                            int capPerRegion, int capServer, double reclaimDistance, long idleMillis, int spawnAttempts,
                            boolean lightRules, boolean enabled, List<ResourceLocation> dimensions, List<SpawnZone> noSpawnZones,
                            boolean respectSafeZones, boolean enclosedCheck, int enclosedMaxCells, int enclosedCellsPerLook,
                            double enclosedPlayerShare) {
        this(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, perPlayerDay, perPlayerNight, maxSpawnsPerEvaluation,
                capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules, enabled, dimensions,
                noSpawnZones, respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, enclosedPlayerShare, List.of());
    }

    public DirectorSettings withSpawnZones(List<SpawnZone> zones) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, perPlayerDay, perPlayerNight,
                maxSpawnsPerEvaluation, capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules,
                enabled, dimensions, noSpawnZones, respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, enclosedPlayerShare,
                List.copyOf(zones));
    }

    public DirectorSettings withLightRules(boolean on) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, perPlayerDay, perPlayerNight,
                maxSpawnsPerEvaluation, capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, on, enabled,
                dimensions, noSpawnZones, respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, enclosedPlayerShare, spawnZones);
    }

    public DirectorSettings withSwitches(boolean on, List<ResourceLocation> inDimensions) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, perPlayerDay, perPlayerNight,
                maxSpawnsPerEvaluation, capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules, on,
                List.copyOf(inDimensions), noSpawnZones, respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, enclosedPlayerShare, spawnZones);
    }

    public DirectorSettings withNoSpawnZones(List<SpawnZone> zones) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, perPlayerDay, perPlayerNight,
                maxSpawnsPerEvaluation, capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules,
                enabled, dimensions, List.copyOf(zones), respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, enclosedPlayerShare, spawnZones);
    }

    public DirectorSettings withEnclosedCheck(boolean on, int maxCells, int cellsPerLook) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, perPlayerDay, perPlayerNight,
                maxSpawnsPerEvaluation, capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules,
                enabled, dimensions, noSpawnZones, respectSafeZones, on, maxCells, cellsPerLook, enclosedPlayerShare, spawnZones);
    }

    /** The same, spots placed between {@code min} and {@code max} blocks (a disaster's weather). */
    public DirectorSettings withDistances(double min, double max) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, min, max, perPlayerDay, perPlayerNight,
                maxSpawnsPerEvaluation, capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules,
                enabled, dimensions, noSpawnZones, respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, enclosedPlayerShare, spawnZones);
    }

    /** The same with other numbers of monsters ({@link FarOut}). */
    DirectorSettings withNumbers(double day, double night, int perLook, int perPlayer, int perRegion) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, day, night,
                perLook, perPlayer, perRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules,
                enabled, dimensions, noSpawnZones, respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, enclosedPlayerShare, spawnZones);
    }

    public DirectorSettings withPlayerShare(double share) {
        return new DirectorSettings(minInterval, maxInterval, clusterRadius, minDistance, maxDistance, perPlayerDay, perPlayerNight,
                maxSpawnsPerEvaluation, capPerPlayer, capPerRegion, capServer, reclaimDistance, idleMillis, spawnAttempts, lightRules,
                enabled, dimensions, noSpawnZones, respectSafeZones, enclosedCheck, enclosedMaxCells, enclosedCellsPerLook, share,
                spawnZones);
    }
}
