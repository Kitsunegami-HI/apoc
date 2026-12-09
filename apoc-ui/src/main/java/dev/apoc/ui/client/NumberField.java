package dev.apoc.ui.client;

import javax.annotation.Nullable;

/**
 * The arithmetic behind {@link NumberInput}: a whole number kept between a minimum and a maximum, typed digit by digit
 * or stepped. While typing, the text may sit below the minimum (typing 12 passes through 1) but never above the
 * maximum (it becomes the maximum); the value is always in range. The first digit after focusing replaces the text.
 */
public final class NumberField {
    /** More digits than this are ignored (keeps it inside a long). */
    static final int MAX_DIGITS = 15;

    private long min;
    private long max;
    private long value;
    @Nullable
    private String typed;
    private boolean fresh;

    public NumberField(long min, long max, long value) {
        this.min = min;
        this.max = Math.max(min, max);
        this.value = clamp(value);
    }

    public long min() {
        return min;
    }

    public long max() {
        return max;
    }

    public long value() {
        return value;
    }

    /** New bounds; the value (and any typed text) is pulled into them. Returns whether the value changed. */
    public boolean range(long min, long max) {
        this.min = min;
        this.max = Math.max(min, max);
        long before = value;
        value = clamp(value);
        if (typed != null && parse(typed) > this.max) typed = Long.toString(this.max);
        return value != before;
    }

    /** Sets the value (clamped), dropping any typed text. Returns whether it changed. */
    public boolean set(long v) {
        long before = value;
        typed = null;
        fresh = false;
        value = clamp(v);
        return value != before;
    }

    /** Adds {@code delta} (clamped). Returns whether the value changed. */
    public boolean step(long delta) {
        long target = delta > 0 && value > Long.MAX_VALUE - delta ? Long.MAX_VALUE
                : delta < 0 && value < Long.MIN_VALUE - delta ? Long.MIN_VALUE : value + delta;
        return set(target);
    }

    /** The field got the keyboard: the next digit replaces the text. */
    public void focus() {
        fresh = true;
    }

    /** Types a character; only digits count. Returns whether the value changed. */
    public boolean type(char c) {
        if (c < '0' || c > '9') return false;
        String text = fresh ? "" : typed != null ? typed : Long.toString(value);
        fresh = false;
        text = text + c;
        while (text.length() > 1 && text.charAt(0) == '0') text = text.substring(1);
        if (text.length() > MAX_DIGITS) return false;
        long v = Long.parseLong(text);
        if (v > max) {
            v = max;
            text = Long.toString(max);
        }
        typed = text;
        long before = value;
        value = clamp(v);
        return value != before;
    }

    /** Deletes the last digit (all of them right after focusing). Returns whether the value changed. */
    public boolean backspace() {
        String text = fresh ? "" : typed != null ? typed : Long.toString(value);
        fresh = false;
        if (!text.isEmpty()) text = text.substring(0, text.length() - 1);
        typed = text;
        long before = value;
        value = clamp(parse(text));
        return value != before;
    }

    /** The number {@code text} reads as; nothing typed yet (empty, or a lone minus sign) is the minimum. */
    private long parse(String text) {
        if (text.isEmpty() || text.equals("-")) return min;
        return Long.parseLong(text);
    }

    /** Stops typing: the text becomes the value again. */
    public void commit() {
        typed = null;
        fresh = false;
    }

    public boolean isTyping() {
        return typed != null;
    }

    /** What the field shows. */
    public String text() {
        return typed != null ? typed : Long.toString(value);
    }

    private long clamp(long v) {
        return Math.max(min, Math.min(max, v));
    }
}
