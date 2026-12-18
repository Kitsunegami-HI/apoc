package dev.apoc.companion.brain;

import dev.apoc.companion.Doing;

/**
 * How a companion stands in a fight (the squad AI plan, 六: 站、蹲、趴):
 * <ul>
 *   <li>standing on the move; against the infected close by (to back off and turn); where only standing has her covered
 *   (leaning out from a high wall);</li>
 *   <li>prone only in the open at long range against those who shoot with no cover about, pinned down with nowhere to go,
 *   or a marksman's rifle or a machine gun firing far; never with the infected within {@link #NO_PRONE_INFECTED} blocks,
 *   never indoors;</li>
 *   <li>crouching otherwise: behind low cover, at mid range, waiting.</li>
 * </ul>
 * Changing takes a moment and holds a while ({@link Keeper}), so she does not flip from one to another.
 */
public final class Stances {
    /** The infected this near (blocks): she stands, to back off and turn. */
    static final double CLOSE_INFECTED = 8;
    /** No prone with the infected this near (blocks). */
    static final double NO_PRONE_INFECTED = 15;
    /** Long range (blocks), for lying down. */
    static final double FAR = 30;

    /** What she stands behind, against what she fights: nothing, cover low enough to crouch behind, or a high wall. */
    public enum Cover { NONE, LOW, HIGH }

    /**
     * How things stand for her.
     *
     * @param moving    she is on her way
     * @param indoors   a roof over her
     * @param infected  how near the nearest of the infected is (blocks; infinite for none known)
     * @param cover     what she has against her target
     * @param leaning   she leans out from a high wall to shoot
     * @param target    how far her target is (blocks; infinite for none)
     * @param shooter   her target fights from afar (a bandit with a gun)
     * @param longGun   her weapon is a marksman's or a machine gun
     * @param pinned    rounds keep her down
     */
    public record Situation(boolean moving, boolean indoors, double infected, Cover cover, boolean leaning, double target, boolean shooter,
                            boolean longGun, boolean pinned) {}

    private Stances() {}

    /** How she should stand now, by the rules. */
    public static Doing.Stance of(Situation s) {
        if (s.moving() || s.infected() <= CLOSE_INFECTED) return Doing.Stance.STAND;
        if (s.cover() == Cover.HIGH && s.leaning()) return Doing.Stance.STAND;
        if (proneAllowed(s) && (s.cover() == Cover.NONE && (s.shooter() && s.target() >= FAR || s.pinned())
                || s.longGun() && s.target() >= FAR && s.cover() != Cover.HIGH)) {
            return Doing.Stance.PRONE;
        }
        return Doing.Stance.CROUCH;
    }

    /** Whether she may lie down at all: not indoors, none of the infected within {@link #NO_PRONE_INFECTED}. */
    public static boolean proneAllowed(Situation s) {
        return !s.indoors() && s.infected() > NO_PRONE_INFECTED;
    }

    /**
     * Keeps her from flipping: a stance wanted holds {@link #SETTLE} ticks before she takes it, and once taken holds at least
     * {@link #HOLD} ticks; standing to move, to face the infected close by, or getting up from prone where it is no longer
     * allowed, comes at once.
     */
    public static final class Keeper {
        static final int SETTLE = 8, HOLD = 30;
        private Doing.Stance now = Doing.Stance.STAND, wanted = Doing.Stance.STAND;
        private long since = Long.MIN_VALUE / 2, wantedSince = Long.MIN_VALUE / 2;

        /** The stance to take at {@code tick}, {@code want} being what the rules say; {@code forced} for one to take at once. */
        public Doing.Stance next(Doing.Stance want, boolean forced, long tick) {
            if (want != wanted) {
                wanted = want;
                wantedSince = tick;
            }
            if (want == now) return now;
            if (forced || tick - wantedSince >= SETTLE && tick - since >= HOLD) {
                now = want;
                since = tick;
            }
            return now;
        }

        public Doing.Stance now() {
            return now;
        }

        /** She has been put in {@code stance} otherwise (on her way, at rest): it counts from {@code tick}. */
        public void set(Doing.Stance stance, long tick) {
            if (stance != now) {
                now = stance;
                since = tick;
            }
            wanted = stance;
            wantedSince = tick;
        }
    }
}
