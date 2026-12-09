package dev.apoc.ui.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The arithmetic under the widgets: scrolling, typed numbers, easing, tab widths, rectangles. */
class LogicTest {
    @Test
    void scrollStaysInRangeAndShowsWhatIsAsked() {
        ScrollState s = new ScrollState();
        s.setSizes(200, 50);
        assertTrue(s.scrolls());
        assertEquals(150, s.max());
        s.scrollBy(1000);
        assertEquals(150, s.offset());
        s.scrollBy(-1000);
        assertEquals(0, s.offset());
        s.ensureVisible(80, 100);
        assertEquals(50, s.offset());
        s.ensureVisible(10, 20);
        assertEquals(10, s.offset());
        s.ensureVisible(30, 40);
        assertEquals(10, s.offset(), "already visible: no move");
        s.setSizes(40, 50);
        assertFalse(s.scrolls());
        assertEquals(0, s.offset(), "content shrank: back in range");
    }

    @Test
    void scrollThumbFollowsTheOffset() {
        ScrollState s = new ScrollState();
        s.setSizes(400, 100);
        assertEquals(25, s.thumbSize(100));
        assertEquals(0, s.thumbPos(100));
        s.setOffset(300);
        assertEquals(75, s.thumbPos(100));
        s.dragThumbTo(37.5, 100);
        assertEquals(150, s.offset(), 1e-9);
        s.setSizes(100_000, 100);
        assertEquals(ScrollState.MIN_THUMB, s.thumbSize(100));
    }

    @Test
    void typedNumbersStayInRange() {
        NumberField f = new NumberField(1, 64, 1);
        f.focus();
        assertTrue(f.type('3'), "first digit replaces");
        assertEquals("3", f.text());
        assertTrue(f.type('2'));
        assertEquals(32, f.value());
        assertTrue(f.type('5'), "325 is over 64");
        assertEquals(64, f.value());
        assertEquals("64", f.text());
        assertFalse(f.type('x'));
        assertTrue(f.backspace());
        assertEquals(6, f.value());
        assertTrue(f.backspace());
        assertEquals("", f.text());
        assertEquals(1, f.value(), "empty is the minimum");
        f.commit();
        assertEquals("1", f.text());
    }

    @Test
    void typingMayPassBelowTheMinimum() {
        NumberField f = new NumberField(5, 100, 5);
        f.focus();
        f.type('1');
        assertEquals("1", f.text(), "the text may be below the minimum while typing");
        assertEquals(5, f.value(), "the value never is");
        f.type('2');
        assertEquals(12, f.value());
    }

    @Test
    void aLoneMinusSignIsNothingTyped() {
        NumberField f = new NumberField(-10, 10, -5);
        assertTrue(f.backspace(), "-5 less its last digit is a lone minus sign");
        assertEquals("-", f.text());
        assertEquals(-10, f.value(), "nothing typed yet is the minimum");
        assertFalse(f.range(-10, 2), "new bounds with a lone minus sign typed");
        f.type('3');
        assertEquals(-3, f.value());
        f.backspace();
        f.backspace();
        assertEquals("", f.text());
        assertEquals(-10, f.value());
    }

    @Test
    void stepsAndNewBoundsClamp() {
        NumberField f = new NumberField(0, 10, 9);
        assertTrue(f.step(5));
        assertEquals(10, f.value());
        assertFalse(f.step(1), "already at the top");
        assertTrue(f.range(0, 4));
        assertEquals(4, f.value());
        assertTrue(f.step(-100));
        assertEquals(0, f.value());
        NumberField big = new NumberField(0, Long.MAX_VALUE, Long.MAX_VALUE - 1);
        big.step(Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, big.value(), "no overflow");
        NumberField empty = new NumberField(3, 1, 0);
        assertEquals(3, empty.max(), "a maximum below the minimum is the minimum");
        assertEquals(3, empty.value());
    }

    @Test
    void transitionsEaseAndEnd() {
        Transition t = new Transition(0);
        t.set(100, 1000, 400);
        assertEquals(0, t.value(1000), 1e-9);
        double mid = t.value(1200);
        assertTrue(mid > 50 && mid < 100, "ease-out is past halfway at half time: " + mid);
        assertEquals(100, t.value(1400), 1e-9);
        assertEquals(1, t.direction(1100));
        assertEquals(0, t.direction(1500));
        t.set(40, 1200, 400);
        assertEquals(mid, t.value(1200), 1e-9, "a new target starts from where it is");
        assertEquals(-1, t.direction(1300));
        t.jump(7);
        assertEquals(7, t.value(1201), 1e-9);
    }

    @Test
    void tabsShrinkTheWidestFirst() {
        assertArrayEquals(new int[] {40, 50}, TabBar.fit(new int[] {40, 50}, 100, 28), "all fit");
        assertArrayEquals(new int[] {30, 45, 45}, TabBar.fit(new int[] {30, 80, 60}, 120, 28), "short names stay whole");
        assertArrayEquals(new int[] {28, 28, 28, 28}, TabBar.fit(new int[] {60, 60, 60, 60}, 90, 28), "never below the minimum");
    }

    @Test
    void rectanglesCutAndNeverGoNegative() {
        Rect r = new Rect(10, 20, 100, 50);
        assertEquals(new Rect(10, 20, 100, 18), r.top(18));
        assertEquals(new Rect(10, 38, 100, 32), r.withoutTop(18));
        assertEquals(new Rect(10, 52, 100, 18), r.bottom(18));
        assertEquals(new Rect(80, 20, 30, 50), r.right(30));
        assertEquals(new Rect(10, 20, 70, 50), r.withoutRight(30));
        assertEquals(new Rect(14, 24, 92, 42), r.inset(4));
        assertEquals(0, r.inset(60).width());
        assertEquals(new Rect(10, 70, 100, 0), r.withoutTop(500));
        assertEquals(new Rect(50, 35, 20, 20), r.centred(20, 20));
        assertTrue(r.contains(10, 20));
        assertFalse(r.contains(110, 20));
        assertEquals(new Rect(100, 50, 120, 140), Rect.centred(320, 240, 120, 140));
    }
}
