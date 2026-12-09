package dev.apoc.ui.client;

/**
 * A rectangle in GUI pixels, for laying out a screen: cut strips off its sides, inset it, centre things in it. Never
 * negative in size: cutting more than there is leaves zero.
 *
 * <pre>{@code
 * Rect window = Rect.centred(width, height, 320, 220);
 * Rect body = window.inset(6);
 * Rect footer = body.bottom(18);
 * Rect list = body.withoutBottom(18 + 4).left(150);
 * }</pre>
 */
public record Rect(int x, int y, int width, int height) {
    public Rect {
        width = Math.max(0, width);
        height = Math.max(0, height);
    }

    /** A {@code width × height} rectangle in the middle of a {@code areaWidth × areaHeight} area at 0,0. */
    public static Rect centred(int areaWidth, int areaHeight, int width, int height) {
        return new Rect((areaWidth - width) / 2, (areaHeight - height) / 2, width, height);
    }

    public int right() {
        return x + width;
    }

    public int bottom() {
        return y + height;
    }

    public int centreX() {
        return x + width / 2;
    }

    public int centreY() {
        return y + height / 2;
    }

    public boolean isEmpty() {
        return width == 0 || height == 0;
    }

    public boolean contains(double px, double py) {
        return px >= x && px < right() && py >= y && py < bottom();
    }

    public Rect inset(int all) {
        return inset(all, all, all, all);
    }

    public Rect inset(int horizontal, int vertical) {
        return inset(horizontal, vertical, horizontal, vertical);
    }

    public Rect inset(int left, int top, int right, int bottom) {
        return new Rect(x + left, y + top, width - left - right, height - top - bottom);
    }

    public Rect grow(int all) {
        return inset(-all);
    }

    public Rect moved(int dx, int dy) {
        return new Rect(x + dx, y + dy, width, height);
    }

    /** The top {@code h} pixels (all of it if shorter). */
    public Rect top(int h) {
        return new Rect(x, y, width, Math.min(h, height));
    }

    /** All but the top {@code h} pixels. */
    public Rect withoutTop(int h) {
        int cut = Math.min(Math.max(0, h), height);
        return new Rect(x, y + cut, width, height - cut);
    }

    public Rect bottom(int h) {
        int keep = Math.min(Math.max(0, h), height);
        return new Rect(x, bottom() - keep, width, keep);
    }

    public Rect withoutBottom(int h) {
        return new Rect(x, y, width, height - Math.min(Math.max(0, h), height));
    }

    public Rect left(int w) {
        return new Rect(x, y, Math.min(w, width), height);
    }

    public Rect withoutLeft(int w) {
        int cut = Math.min(Math.max(0, w), width);
        return new Rect(x + cut, y, width - cut, height);
    }

    public Rect right(int w) {
        int keep = Math.min(Math.max(0, w), width);
        return new Rect(right() - keep, y, keep, height);
    }

    public Rect withoutRight(int w) {
        return new Rect(x, y, width - Math.min(Math.max(0, w), width), height);
    }

    /** A {@code w × h} rectangle centred in this one (it may stick out if larger). */
    public Rect centred(int w, int h) {
        return new Rect(x + (width - w) / 2, y + (height - h) / 2, w, h);
    }

    /** This one with its height {@code h}, centred vertically where it was. */
    public Rect middle(int h) {
        return new Rect(x, y + (height - h) / 2, width, h);
    }
}
