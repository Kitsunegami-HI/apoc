package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.client.squad.KeyGesture;
import dev.apoc.companion.client.squad.KeyGesture.Result;
import org.junit.jupiter.api.Test;

/**
 * What a press of the squad command key comes to (design doc: companions, squad AI, the command key): up within 250 ms
 * with nothing else pressed, a tap; held past it, the wheel, and letting go gives; another key pressed while held, or the
 * keyboard taken away, nothing.
 */
class KeyGestureTest {
    private static final long T0 = 1_000_000;

    @Test
    void aQuickPressIsATap() {
        KeyGesture k = new KeyGesture();
        assertEquals(Result.NONE, k.press(T0));
        assertEquals(Result.NONE, k.tick(T0 + 100));
        assertEquals(Result.TAP, k.release(T0 + 120));
        assertFalse(k.down());
    }

    @Test
    void justUnderTheHoldIsStillATap() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        assertEquals(Result.NONE, k.tick(T0 + KeyGesture.HOLD_MS - 1));
        assertEquals(Result.TAP, k.release(T0 + KeyGesture.HOLD_MS - 1));
    }

    @Test
    void heldPastTheHoldOpensTheWheelAndLettingGoGives() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        assertEquals(Result.OPEN, k.tick(T0 + KeyGesture.HOLD_MS));
        assertTrue(k.wheelOpen());
        // It opens once.
        assertEquals(Result.NONE, k.tick(T0 + 900));
        assertEquals(Result.ISSUE, k.release(T0 + 1200));
        assertFalse(k.wheelOpen());
        assertFalse(k.down());
    }

    @Test
    void anotherKeyWhileHeldSpoilsATap() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        assertEquals(Result.NONE, k.other());
        assertFalse(k.live());
        // Held on past the hold time: no wheel either.
        assertEquals(Result.NONE, k.tick(T0 + 1000));
        assertFalse(k.wheelOpen());
        assertEquals(Result.NONE, k.release(T0 + 1100));
        // And the next press is itself again.
        k.press(T0 + 2000);
        assertEquals(Result.TAP, k.release(T0 + 2050));
    }

    @Test
    void anotherKeyWithTheWheelOpenClosesItGivingNothing() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        k.tick(T0 + 300);
        assertEquals(Result.CANCEL, k.other());
        assertFalse(k.wheelOpen());
        assertEquals(Result.NONE, k.release(T0 + 600));
    }

    @Test
    void theKeyboardTakenAwayGivesNothing() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        assertEquals(Result.NONE, k.abort());
        assertEquals(Result.NONE, k.release(T0 + 50));
        k.press(T0 + 1000);
        k.tick(T0 + 1300);
        assertEquals(Result.CANCEL, k.abort());
        assertEquals(Result.NONE, k.release(T0 + 1400));
    }

    @Test
    void anotherKeyWithTheKeyUpDoesNothing() {
        KeyGesture k = new KeyGesture();
        assertEquals(Result.NONE, k.other());
        assertEquals(Result.NONE, k.abort());
        assertEquals(Result.TAP, press(k, T0, 80));
    }

    @Test
    void aRepeatedPressDoesNotRestartTheClock() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        k.press(T0 + 200);
        assertEquals(Result.OPEN, k.tick(T0 + KeyGesture.HOLD_MS));
    }

    /** A frame so late that the key went up past the hold time before the wheel could open: nothing, no wheel was shown. */
    @Test
    void heldLongWithNoFrameBetweenGivesNothing() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        assertEquals(Result.NONE, k.release(T0 + 400));
        k.press(T0 + 1000);
        assertEquals(Result.NONE, k.release(T0 + 1000 + KeyGesture.HOLD_MS), "held exactly the hold time is no tap");
    }

    @Test
    void aResetForgetsThePress() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        k.tick(T0 + 300);
        k.reset();
        assertFalse(k.down());
        assertEquals(Result.NONE, k.release(T0 + 400));
    }

    private static Result press(KeyGesture k, long at, long length) {
        k.press(at);
        k.tick(at + length / 2);
        return k.release(at + length);
    }

    /** The mouse wheel turned while it is held (whom the orders are for): no tap; held on, the wheel opens all the same. */
    @Test
    void scrollingWhileHeldIsNoTapButTheWheelStillOpens() {
        KeyGesture k = new KeyGesture();
        k.press(T0);
        k.scrolled();
        assertEquals(Result.NONE, k.release(T0 + 100), "a quick press with the wheel turned pinged");
        k.press(T0 + 1000);
        k.scrolled();
        assertEquals(Result.OPEN, k.tick(T0 + 1000 + KeyGesture.HOLD_MS));
        assertEquals(Result.ISSUE, k.release(T0 + 1600));
        // The next press is itself again.
        k.press(T0 + 3000);
        assertEquals(Result.TAP, k.release(T0 + 3050));
        // Turned with the key up, nothing.
        k.scrolled();
        k.press(T0 + 4000);
        assertEquals(Result.TAP, k.release(T0 + 4050));
    }
}
