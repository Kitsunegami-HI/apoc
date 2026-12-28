package dev.apoc.raid.surge;

import dev.apoc.lib.region.SurgePhase;
import net.minecraft.util.RandomSource;

/**
 * The surge clock's numbers (design doc: corpses and surges). Times are in minutes of active time (ticks with someone
 * online). The running server reads them from the config ({@code RaidConfig.surge()}); tests pass their own.
 *
 * @param enabled             whether the clock runs at all
 * @param calmMinutes         between surges, on average...
 * @param calmJitterMinutes   ...give or take this much
 * @param warningMinutes      the warning before the waves
 * @param waveMinutes         the waves
 * @param waveIntervalSeconds one wave every this many seconds, the first as the waves begin
 * @param ebbMinutes          what is left withdraws at its end
 * @param aftermathMinMinutes the aftermath lasts at least...
 * @param aftermathMaxMinutes ...and at most this long
 * @param carryOver           the share of withdrawn surge monsters that come back with the next surge's waves
 * @param miasmaPerWithdrawn  miasma each withdrawn monster leaves in the region it withdrew from
 * @param waveSpawnsPerPlayer monsters each wave adds around each player, on top of the director's own looks
 * @param season              how surges grow within a season, and the peace after it
 */
public record SurgeRules(boolean enabled, double calmMinutes, double calmJitterMinutes, double warningMinutes, double waveMinutes,
                         double waveIntervalSeconds, double ebbMinutes, double aftermathMinMinutes, double aftermathMaxMinutes,
                         double carryOver, double miasmaPerWithdrawn, int waveSpawnsPerPlayer, Season season) {
    public static final long TICKS_PER_MINUTE = 1200;

    /** The design doc's numbers. */
    public static final SurgeRules DEFAULT = new SurgeRules(true, 100, 15, 5, 10, 45, 2, 10, 15, 0.5, 0.5, 4, new Season(6, 1.05, 0.93, 150));

    /**
     * A season: so many surges, each one larger than the last and sooner after it, and then a long calm, the peace.
     *
     * @param surges       how many; 0: no seasons, every surge is like the first
     * @param growth       each is as large as the one before times this
     * @param calmFactor   the calm before each is as long as the one before times this
     * @param peaceMinutes how long the calm after the last of a season is
     */
    public record Season(int surges, double growth, double calmFactor, double peaceMinutes) {}

    /** Which surge of its season the {@code surge}th of all is, from 1; without seasons, which of all; 0 before the first. */
    public int inSeason(int surge) {
        return season.surges() <= 0 || surge <= 0 ? Math.max(0, surge) : (surge - 1) % season.surges() + 1;
    }

    /** Whether the calm after the {@code surge}th surge of all is the peace between two seasons. */
    public boolean peaceAfter(int surge) {
        return season.surges() > 0 && surge > 0 && surge % season.surges() == 0;
    }

    /** How large the {@code surge}th surge of all is, next to the first of a season. */
    public double scale(int surge) {
        return season.surges() <= 0 ? 1 : Math.pow(season.growth(), Math.max(0, inSeason(surge) - 1));
    }

    /**
     * How long a phase entered now lasts, in active ticks; calm and aftermath vary, by {@code random}. At least one tick.
     *
     * @param surge how many surges there have been, this one with them
     */
    public long length(SurgePhase phase, int surge, RandomSource random) {
        double minutes = switch (phase) {
            case CALM -> {
                double jitter = (random.nextDouble() * 2 - 1) * calmJitterMinutes;
                if (peaceAfter(surge)) yield season.peaceMinutes() + jitter;
                yield (calmMinutes + jitter) * (season.surges() <= 0 ? 1 : Math.pow(season.calmFactor(), Math.max(0, surge) % season.surges()));
            }
            case WARNING -> warningMinutes;
            case WAVE -> waveMinutes;
            case EBB -> ebbMinutes;
            case AFTERMATH -> aftermathMinMinutes + random.nextDouble() * Math.max(0, aftermathMaxMinutes - aftermathMinMinutes);
        };
        return Math.max(1, Math.round(minutes * TICKS_PER_MINUTE));
    }

    /** How long a phase is that has not begun, in active ticks: what {@link #length} varies round. */
    long usual(SurgePhase phase, int surge) {
        double minutes = switch (phase) {
            case CALM -> peaceAfter(surge) ? season.peaceMinutes() : calmMinutes * (season.surges() <= 0 ? 1 : Math.pow(season.calmFactor(), Math.max(0, surge) % season.surges()));
            case WARNING -> warningMinutes;
            case WAVE -> waveMinutes;
            case EBB -> ebbMinutes;
            case AFTERMATH -> (aftermathMinMinutes + Math.max(aftermathMinMinutes, aftermathMaxMinutes)) / 2;
        };
        return Math.max(1, Math.round(minutes * TICKS_PER_MINUTE));
    }

    /**
     * How many of those withdrawn in each region are owed there: {@code carryOver} of the total, rounded once, shared
     * out by each region's exact part rounded down, the rest one each to the regions with the largest remainders (the
     * first of equals). Ten players alone in ten regions, one withdrawn each, owe five, not ten.
     */
    public int[] carried(int[] withdrawn) {
        double total = 0;
        int[] owed = new int[withdrawn.length];
        double[] rest = new double[withdrawn.length];
        int given = 0;
        for (int i = 0; i < withdrawn.length; i++) {
            double exact = Math.max(0, withdrawn[i]) * carryOver;
            total += exact;
            owed[i] = (int) Math.floor(exact);
            rest[i] = exact - owed[i];
            given += owed[i];
        }
        for (int left = (int) Math.round(total) - given; left > 0; left--) {
            int best = -1;
            for (int i = 0; i < rest.length; i++) if (rest[i] > 0 && (best < 0 || rest[i] > rest[best])) best = i;
            if (best < 0) break;
            owed[best]++;
            rest[best] = 0;
        }
        return owed;
    }

    public long waveIntervalTicks() {
        return Math.max(1, Math.round(waveIntervalSeconds * 20));
    }

    /** The phase after {@code phase}. */
    public static SurgePhase next(SurgePhase phase) {
        return switch (phase) {
            case CALM -> SurgePhase.WARNING;
            case WARNING -> SurgePhase.WAVE;
            case WAVE -> SurgePhase.EBB;
            case EBB -> SurgePhase.AFTERMATH;
            case AFTERMATH -> SurgePhase.CALM;
        };
    }
}
