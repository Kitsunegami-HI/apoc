package dev.apoc.raid.director;

import net.minecraft.util.Mth;

/**
 * What the director does where regions are of a higher tier, which is to say further from 0,0 ({@code [farEnd]} in the
 * config): at tier 1 what the rest of its numbers say, at tier 5 so many times that, and in between on a straight line. How
 * strong each of them is there is apoc-mobs' own.
 *
 * @param enabled whether any of this happens; off, all regions are as those of tier 1
 * @param count  times as many around each player
 * @param caps   times as many at most near a player, in a region and in one look
 * @param elites times the elites' share, and as many more of them in a region; at the far end they come to anyone
 * @param miasma the pools are read there as if the region's miasma were at least this, whoever the players are
 */
public record FarOut(boolean enabled, double count, double caps, double elites, double miasma) {
    public static final int TIERS = 5;
    public static final FarOut DEFAULT = new FarOut(true, 4, 3, 8, 100);

    /** How far out a region of {@code tier} is: 0 to 1. */
    public double of(int tier) {
        return !enabled ? 0 : (Mth.clamp(tier, 1, TIERS) - 1) / (TIERS - 1.0);
    }

    private static double times(double far, double end) {
        return 1 + (end - 1) * far;
    }

    DirectorSettings widen(DirectorSettings s, int tier) {
        double far = of(tier), count = times(far, this.count), caps = times(far, this.caps);
        return far == 0 ? s : s.withNumbers(s.perPlayerDay() * count, s.perPlayerNight() * count, (int) Math.round(s.maxSpawnsPerEvaluation() * caps),
                (int) Math.round(s.capPerPlayer() * caps), (int) Math.round(s.capPerRegion() * caps));
    }

    int spawns(int most, int tier) {
        return (int) Math.round(most * times(of(tier), caps));
    }

    DirectorRoles widen(DirectorRoles r, int tier) {
        double far = of(tier);
        return far == 0 ? r : new DirectorRoles(r.shares(), r.surgeEliteFactor(), (int) Math.round(r.elitesPerRegion() * times(far, elites)), r.bossesPerRegion());
    }

    float miasma(float here, int tier) {
        return (float) Math.max(here, miasma * of(tier));
    }

    /** What the elites' share is multiplied by: {@code scale} by the players, and more the further out. */
    double elites(double scale, int tier) {
        double far = of(tier);
        return Math.max(scale, far) * times(far, elites);
    }
}
