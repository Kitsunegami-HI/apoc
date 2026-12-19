package dev.apoc.companion.client.squad;

/**
 * What a press of the squad command key comes to, from when it goes down and up and what else is pressed meanwhile
 * (design doc: companions, squad AI, the command key). Up within {@link #HOLD_MS} with nothing else pressed: a tap, a
 * ping. Held that long: the wheel opens, and letting go gives what the pointer is on. Another key pressed while it is held
 * (TaCZ uses Alt as a modifier, for Alt+R and Alt+T), or the game taking the keyboard away (a screen, the window losing
 * focus): nothing comes of this press, and an open wheel closes. The mouse wheel turned while it is held picks whom the
 * orders are for ({@link #scrolled}): such a press is no tap, though the wheel still opens. Times are in milliseconds,
 * from any clock.
 */
public final class KeyGesture {
    /** How long a press may last and still be a tap; held this long, the wheel opens. */
    public static final long HOLD_MS = 250;

    /** What the caller is to do. */
    public enum Result {
        NONE,
        /** Ping what the crosshair is on. */
        TAP,
        /** Open the wheel on what the crosshair is on. */
        OPEN,
        /** Close the wheel, giving what the pointer is on. */
        ISSUE,
        /** Close the wheel, giving nothing. */
        CANCEL
    }

    private enum State {
        /** The key is up. */
        IDLE,
        /** Down, not yet long enough for the wheel. */
        PRESSED,
        /** Down, the wheel open. */
        WHEEL,
        /** Down, but nothing will come of it: up again, it is over. */
        SPOILED
    }

    private State state = State.IDLE;
    private long pressedAt;
    /** The mouse wheel was turned during this press: letting go in time is no tap. */
    private boolean scrolled;

    /** The key went down at {@code now}. A press while it is down (a repeat) changes nothing. */
    public Result press(long now) {
        if (state == State.IDLE) {
            state = State.PRESSED;
            pressedAt = now;
            scrolled = false;
        }
        return Result.NONE;
    }

    /** Time passes: held long enough, the wheel opens. Call it every frame. */
    public Result tick(long now) {
        if (state == State.PRESSED && now - pressedAt >= HOLD_MS) {
            state = State.WHEEL;
            return Result.OPEN;
        }
        return Result.NONE;
    }

    /**
     * The key went up at {@code now}. Up in time it was a tap; with the wheel open, it gives what the pointer is on. Held
     * long enough without the wheel having opened (no frame came in between), nothing: no wheel was there to choose from.
     */
    public Result release(long now) {
        State was = state;
        state = State.IDLE;
        return switch (was) {
            case PRESSED -> now - pressedAt < HOLD_MS && !scrolled ? Result.TAP : Result.NONE;
            case WHEEL -> Result.ISSUE;
            case IDLE, SPOILED -> Result.NONE;
        };
    }

    /**
     * The mouse wheel was turned while the key is held (to pick whom the orders are for): letting go in time is no tap; the
     * wheel opens all the same, held long enough.
     */
    public void scrolled() {
        if (state != State.IDLE) scrolled = true;
    }

    /** Another key went down while this one is held: nothing comes of this press. */
    public Result other() {
        return spoil();
    }

    /** The game took the keyboard away (a screen opened, the window lost focus): nothing comes of this press. */
    public Result abort() {
        return spoil();
    }

    private Result spoil() {
        State was = state;
        if (was == State.PRESSED || was == State.WHEEL) state = State.SPOILED;
        return was == State.WHEEL ? Result.CANCEL : Result.NONE;
    }

    /** Whether the key is down and something may yet come of it. */
    public boolean live() {
        return state == State.PRESSED || state == State.WHEEL;
    }

    public boolean wheelOpen() {
        return state == State.WHEEL;
    }

    /** Whether the key is down, spoiled or not. */
    public boolean down() {
        return state != State.IDLE;
    }

    /** Forgets the press, the key having gone up unseen. */
    public void reset() {
        state = State.IDLE;
    }
}
