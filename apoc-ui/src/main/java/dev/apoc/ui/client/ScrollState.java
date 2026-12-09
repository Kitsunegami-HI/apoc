package dev.apoc.ui.client;

/**
 * How far a list or text is scrolled: the content's height, the visible height, the offset (kept in range) and the
 * scrollbar's thumb. Plain arithmetic, shared by the scrolling widgets.
 */
public final class ScrollState {
    /** The thumb is never shorter than this. */
    static final int MIN_THUMB = 8;

    private int content;
    private int viewport;
    private double offset;

    public void setSizes(int content, int viewport) {
        this.content = Math.max(0, content);
        this.viewport = Math.max(0, viewport);
        setOffset(offset);
    }

    public int content() {
        return content;
    }

    public int viewport() {
        return viewport;
    }

    public double offset() {
        return offset;
    }

    public int max() {
        return Math.max(0, content - viewport);
    }

    public boolean scrolls() {
        return content > viewport;
    }

    public void setOffset(double value) {
        offset = Math.max(0, Math.min(max(), value));
    }

    public void scrollBy(double delta) {
        setOffset(offset + delta);
    }

    /** Scrolls the least that shows all of {@code top}…{@code bottom} (content coordinates), or its top if too tall. */
    public void ensureVisible(int top, int bottom) {
        if (bottom - top >= viewport || top < offset) setOffset(top);
        else if (bottom > offset + viewport) setOffset(bottom - viewport);
    }

    /** The thumb's length on a track {@code track} pixels long. */
    public int thumbSize(int track) {
        if (!scrolls() || content == 0) return track;
        return Math.min(track, Math.max(MIN_THUMB, (int) ((long) track * viewport / content)));
    }

    /** The thumb's start along the track. */
    public int thumbPos(int track) {
        int room = track - thumbSize(track);
        return max() == 0 || room <= 0 ? 0 : (int) Math.round(room * offset / max());
    }

    /** Sets the offset that puts the thumb's start at {@code pos} along the track. */
    public void dragThumbTo(double pos, int track) {
        int room = track - thumbSize(track);
        setOffset(room <= 0 ? 0 : pos / room * max());
    }
}
