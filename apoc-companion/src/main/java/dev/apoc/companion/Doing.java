package dev.apoc.companion;

/**
 * What she is doing that her clips show and vanilla does not sync (the companion spec, section 9): how she stands, how she
 * holds a gun, how she leans. Set on the server (by what drives her), synced to clients, which pick her clips from it.
 */
public final class Doing {
    private Doing() {}

    /** How she stands; sitting and lying (on her side, at rest) come last, so the others keep their numbers. */
    public enum Stance { STAND, CROUCH, PRONE, SIT, LIE }

    /** How she holds a gun: down, with no one about; ready; aimed. */
    public enum Gun { LOWERED, HOLD, AIM }

    public enum Lean { NONE, LEFT, RIGHT, OVER }

    static <E extends Enum<E>> E of(Class<E> type, int ordinal) {
        E[] all = type.getEnumConstants();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : all[0];
    }
}
