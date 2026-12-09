package dev.apoc.raid.disaster;

import java.util.Optional;

/**
 * The disaster schedule's numbers (design doc: apoc-raid, M2 disasters), from {@code [disasters]} in the server config;
 * tests pass their own. Times are in minutes of active time.
 *
 * @param enabled            run the schedule; off, it stands still where it was and nothing is on
 * @param chance             the chance of a disaster in each surge calm
 * @param afterSurgeMinutes  a disaster begins at least this long after the calm does...
 * @param beforeSurgeMinutes ...and is over at least this long before the next surge's warning
 */
public record DisasterRules(boolean enabled, double chance, double afterSurgeMinutes, double beforeSurgeMinutes) {
    public static final DisasterRules DEFAULT = new DisasterRules(true, 0.6, 15, 10);

    /**
     * When a disaster that lasts at most {@code longest} may begin, in a calm from {@code calmStart} to {@code calmEnd}
     * (active ticks); empty if it does not fit.
     */
    public Optional<Window> window(long calmStart, long calmEnd, long longest) {
        long from = calmStart + DisasterKind.ticks(afterSurgeMinutes);
        long to = calmEnd - DisasterKind.ticks(beforeSurgeMinutes) - Math.max(0, longest);
        return to >= from ? Optional.of(new Window(from, to)) : Optional.empty();
    }

    /** A disaster begins between {@code from} and {@code to}, both included. */
    public record Window(long from, long to) {
        /** The tick a roll of {@code r} (0-1) picks, evenly over the window. */
        public long at(double r) {
            return from + Math.min(to - from, (long) Math.floor(Math.max(0, r) * (to - from + 1)));
        }
    }
}
