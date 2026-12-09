package dev.apoc.raid.director;

import dev.apoc.lib.region.SurgePhase;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.util.RandomSource;

/**
 * How the director shares its spawns among the roles of the pools' entries (design doc: spawn director and gate):
 * it draws a role by these shares, among the roles that have an entry that fits right now, then an entry of that role by
 * weight. Elites and bosses also have a cap per region, counting every one there (the director's, and any mob tagged
 * {@code #apoc:elite} or {@code #apoc:boss}). The running director reads these from the config ({@code RaidConfig.roles()}).
 *
 * @param shares            each role's share; a role left out, or at 0, is never drawn
 * @param surgeEliteFactor  during a surge's waves the elites' share is multiplied by this
 * @param elitesPerRegion   elites in one region at once, at most
 * @param bossesPerRegion   bosses in one region at once, at most
 */
public record DirectorRoles(Map<SpawnPool.Role, Double> shares, double surgeEliteFactor, int elitesPerRegion, int bossesPerRegion) {
    /**
     * Shares for a regular region (design doc: main at least 70%, mixed in 10-20%, elites and ambient up to 5% each);
     * bosses only come from arenas and season ends, so 0 here.
     */
    public static final DirectorRoles DEFAULT = new DirectorRoles(Map.of(SpawnPool.Role.MAIN, 0.75, SpawnPool.Role.MIXED_IN, 0.15,
            SpawnPool.Role.ELITE, 0.03, SpawnPool.Role.BOSS, 0.0, SpawnPool.Role.AMBIENT, 0.04, SpawnPool.Role.SCAVENGER, 0.03), 2, 2, 1);

    public DirectorRoles {
        EnumMap<SpawnPool.Role, Double> copy = new EnumMap<>(SpawnPool.Role.class);
        shares.forEach((role, share) -> copy.put(role, Math.max(0, share)));
        shares = Map.copyOf(copy);
    }

    /** A role's share now: the elites' grows during the waves. */
    public double share(SpawnPool.Role role, SurgePhase surge) {
        double share = shares.getOrDefault(role, 0.0);
        return role == SpawnPool.Role.ELITE && surge == SurgePhase.WAVE ? share * surgeEliteFactor : share;
    }

    /** At most how many of {@code role} one region holds at once; unlimited for the other roles. */
    public int capPerRegion(SpawnPool.Role role) {
        return switch (role) {
            case ELITE -> elitesPerRegion;
            case BOSS -> bossesPerRegion;
            default -> Integer.MAX_VALUE;
        };
    }

    /**
     * Draws a role by its share among those that some entry in {@code entries} has, then one of its entries by weight.
     * Empty when no role with a share has an entry.
     */
    public Optional<SpawnPool.Entry> pick(List<SpawnPool.Entry> entries, SurgePhase surge, RandomSource random) {
        return pick(entries, surge, 1, random);
    }

    /**
     * {@link #pick}, the elites' share multiplied by {@code eliteScale} (the players' difficulty and the regional one,
     * {@code Pressure}); at 0 no elite is drawn.
     */
    public Optional<SpawnPool.Entry> pick(List<SpawnPool.Entry> entries, SurgePhase surge, double eliteScale, RandomSource random) {
        EnumMap<SpawnPool.Role, Double> present = new EnumMap<>(SpawnPool.Role.class);
        for (SpawnPool.Entry e : entries) {
            double share = share(e.role(), surge) * (e.role() == SpawnPool.Role.ELITE ? Math.max(0, eliteScale) : 1);
            if (share > 0) present.put(e.role(), share);
        }
        if (present.isEmpty()) return Optional.empty();
        double total = present.values().stream().mapToDouble(Double::doubleValue).sum();
        double roll = random.nextDouble() * total;
        SpawnPool.Role role = null;
        for (Map.Entry<SpawnPool.Role, Double> e : present.entrySet()) {
            role = e.getKey();
            roll -= e.getValue();
            if (roll < 0) break;
        }
        SpawnPool.Role drawn = role;
        return Optional.of(Director.pickEntry(entries.stream().filter(e -> e.role() == drawn).toList(), random));
    }
}
