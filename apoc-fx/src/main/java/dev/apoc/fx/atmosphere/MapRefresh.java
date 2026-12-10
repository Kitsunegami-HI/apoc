package dev.apoc.fx.atmosphere;

/**
 * When the particles' height map around the camera is read again: each {@code ticks} ticks, when the camera has moved
 * {@code move} blocks from where it was read, and always the first tick after {@link #invalidate} (particles gone and
 * back, leaving the world) or in another level than the map was read in (a change of dimension or of world). The age
 * only counts while the map is valid and goes back to 0 with each read, so it cannot run past {@code ticks}.
 */
public final class MapRefresh {
    private final int ticks, move;
    private int age, centerX, centerZ;
    private boolean valid;
    /** What the map was read in (the client's level); held only while the map stands. */
    private Object level;

    public MapRefresh(int ticks, int move) {
        this.ticks = ticks;
        this.move = move;
    }

    /** The map no longer stands: read it again at the next {@link #due}. */
    public void invalidate() {
        valid = false;
        level = null;
    }

    /**
     * Each tick while particles show, with the level and the camera's column: whether to read the map now, around that
     * column.
     */
    public boolean due(Object in, int x, int z) {
        if (valid && in == level && ++age < ticks && Math.abs(x - centerX) < move && Math.abs(z - centerZ) < move) return false;
        valid = true;
        level = in;
        age = 0;
        centerX = x;
        centerZ = z;
        return true;
    }
}
