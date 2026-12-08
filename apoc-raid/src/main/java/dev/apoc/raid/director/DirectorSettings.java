package dev.apoc.raid.director;

/**
 * The director's numbers. The running director reads them from the server config ({@code RaidConfig.director()});
 * GameTests pass their own.
 *
 * @param minInterval            fewest ticks between two looks at one cluster
 * @param maxInterval            most ticks between two looks at one cluster
 * @param clusterRadius          players this close (chained) share a cluster
 * @param minDistance            no spawn closer than this to any player
 * @param maxDistance            no spawn farther than this from the cluster player it is placed around
 * @param perPlayerDay           monsters wanted around each active player by day
 * @param perPlayerNight         the same by night
 * @param maxSpawnsPerEvaluation spawns per look at most
 * @param capPerPlayer           director monsters near a cluster, per player in it
 * @param capPerRegion           director monsters in one region
 * @param capServer              director monsters on the server
 * @param reclaimDistance        idle director monsters farther than this from every player are removed
 * @param idleMillis             a player idle this long counts as 0.3 of a player
 * @param spawnAttempts          spots tried per spawn before giving up until the next look
 * @param lightRules             monsters only where block light is at most the dimension's limit for monsters
 */
public record DirectorSettings(int minInterval, int maxInterval, double clusterRadius, double minDistance, double maxDistance,
                               double perPlayerDay, double perPlayerNight, int maxSpawnsPerEvaluation, int capPerPlayer,
                               int capPerRegion, int capServer, double reclaimDistance, long idleMillis, int spawnAttempts,
                               boolean lightRules) {
    /** The design doc's numbers (apoc-raid, spawn director and gate). */
    public static final DirectorSettings DEFAULT = new DirectorSettings(20, 40, 64, 24, 64, 3, 8, 4, 30, 60, 300, 96,
            5 * 60_000L, 12, true);
}
