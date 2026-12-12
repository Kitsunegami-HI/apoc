package dev.apoc.map.client;

import dev.apoc.map.TerrainTile;

/**
 * Where a map looks and how far out: the block at its centre, blocks per GUI pixel, and optionally an area its centre
 * may not leave. Pure arithmetic, tested on its own; {@link TerrainMapWidget} keeps one.
 */
public final class MapViewport {
    private int left, top, width, height;
    private double centerX, centerZ, blocksPerPixel = 2;
    private double minBlocksPerPixel = 0.25, maxBlocksPerPixel = 64;
    private boolean bounded;
    private double minX, minZ, maxX, maxZ;

    public MapViewport(int left, int top, int width, int height) {
        setRect(left, top, width, height);
    }

    public void setRect(int left, int top, int width, int height) {
        this.left = left;
        this.top = top;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
    }

    public int left() {
        return left;
    }

    public int top() {
        return top;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public double centerX() {
        return centerX;
    }

    public double centerZ() {
        return centerZ;
    }

    public double blocksPerPixel() {
        return blocksPerPixel;
    }

    public void center(double blockX, double blockZ) {
        centerX = blockX;
        centerZ = blockZ;
        clamp();
    }

    /** Blocks per GUI pixel, kept within the zoom range. */
    public void zoom(double blocksPerPixel) {
        this.blocksPerPixel = Math.max(minBlocksPerPixel, Math.min(maxBlocksPerPixel, blocksPerPixel));
    }

    public void zoomRange(double min, double max) {
        if (!(min > 0) || max < min) throw new IllegalArgumentException("zoom range " + min + "–" + max);
        minBlocksPerPixel = min;
        maxBlocksPerPixel = max;
        zoom(blocksPerPixel);
    }

    /** Keeps the centre inside an area of blocks (both corners included); {@link #unbound()} lifts it. */
    public void bound(double minX, double minZ, double maxX, double maxZ) {
        bounded = true;
        this.minX = Math.min(minX, maxX);
        this.maxX = Math.max(minX, maxX);
        this.minZ = Math.min(minZ, maxZ);
        this.maxZ = Math.max(minZ, maxZ);
        clamp();
    }

    public void unbound() {
        bounded = false;
    }

    /** Shows the area of blocks whole, as close as the zoom range allows, and centres on it. */
    public void fit(double minX, double minZ, double maxX, double maxZ) {
        zoom(Math.max(Math.abs(maxX - minX) / width, Math.abs(maxZ - minZ) / height));
        center((minX + maxX) / 2, (minZ + maxZ) / 2);
    }

    public double toScreenX(double blockX) {
        return left + width / 2.0 + (blockX - centerX) / blocksPerPixel;
    }

    public double toScreenY(double blockZ) {
        return top + height / 2.0 + (blockZ - centerZ) / blocksPerPixel;
    }

    public double toBlockX(double screenX) {
        return centerX + (screenX - left - width / 2.0) * blocksPerPixel;
    }

    public double toBlockZ(double screenY) {
        return centerZ + (screenY - top - height / 2.0) * blocksPerPixel;
    }

    /** Moves the map with the mouse: dragging right shows what lies to the west. */
    public void pan(double screenDx, double screenDy) {
        centerX -= screenDx * blocksPerPixel;
        centerZ -= screenDy * blocksPerPixel;
        clamp();
    }

    /** Zooms by a factor (above 1 is further out), keeping the block under the given screen position where it is. */
    public void zoomAt(double screenX, double screenY, double factor) {
        double bx = toBlockX(screenX), bz = toBlockZ(screenY);
        zoom(blocksPerPixel * factor);
        centerX = bx - (screenX - left - width / 2.0) * blocksPerPixel;
        centerZ = bz - (screenY - top - height / 2.0) * blocksPerPixel;
        clamp();
    }

    /**
     * The coarsest level of detail that still gives each physical pixel its own sample: finer would send more than the
     * screen can show. Never finer than {@link #FINEST_LOD}.
     *
     * @param guiScale physical pixels per GUI pixel
     */
    public int lod(double guiScale) {
        double perSample = blocksPerPixel / (TerrainTile.FINEST_STEP * Math.max(guiScale, 1e-6));
        int lod = (int) Math.ceil(Math.log(perSample) / Math.log(2) - 1e-9);
        return Math.max(FINEST_LOD, Math.min(TerrainTile.LEVELS - 1, lod));
    }

    /**
     * The finest level a map draws: 4 blocks a sample, as fine as maps were before the far view got its 2-block level.
     * Finer would take four times the memory and textures for a picture that barely changes.
     */
    public static final int FINEST_LOD = 1;

    private void clamp() {
        if (!bounded) return;
        centerX = Math.max(minX, Math.min(maxX, centerX));
        centerZ = Math.max(minZ, Math.min(maxZ, centerZ));
    }
}
