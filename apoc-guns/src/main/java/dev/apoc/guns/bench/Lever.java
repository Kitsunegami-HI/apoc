package dev.apoc.guns.bench;

/**
 * The bench's lever, through four strokes: a case is struck, primed, filled and its bullet pressed in. Held down, it goes
 * down and on to the next stroke by itself. Let go near the bottom a stroke is done, and done well; before that it springs
 * back; a little later it is done, but not well, which the primer does not bear.
 */
public final class Lever {
    enum Result {
        /** Nothing has come of it yet. */
        NONE,
        /** A stroke is done. */
        DONE,
        /** And done well. */
        WELL,
        /** The primer has gone off. */
        BANG
    }

    public static final int STROKES = 4, PRIMER = 1;
    /** How long a stroke is, in ticks; from where on it is done well, and from where on no more. */
    public static final int LENGTH = 20, GOOD = 13, HARD = 17;

    private int stroke, at, well;
    private boolean held;

    int stroke() {
        return stroke;
    }

    int at() {
        return at;
    }

    int well() {
        return well;
    }

    boolean held() {
        return held;
    }

    boolean done() {
        return stroke >= STROKES;
    }

    void hold() {
        if (!done()) held = true;
    }

    /** A tick. */
    Result tick() {
        if (!held || ++at < LENGTH) return Result.NONE;
        return next(false);
    }

    /** @param primed whether there is a primer, to go off */
    Result letGo(boolean primed) {
        if (!held) return Result.NONE;
        held = false;
        if (at < GOOD) {
            at = 0;
            return Result.NONE;
        }
        if (at < HARD) return next(true);
        if (stroke != PRIMER || !primed) return next(false);
        reset();
        return Result.BANG;
    }

    private Result next(boolean good) {
        at = 0;
        stroke++;
        if (good) well++;
        if (done()) held = false;
        return good ? Result.WELL : Result.DONE;
    }

    void reset() {
        stroke = at = well = 0;
        held = false;
    }

    /** How many come of a box of {@code box}, for what has been done well: each time a tenth more. */
    public static int made(int box, int well) {
        return box * (10 + well) / 10;
    }
}
