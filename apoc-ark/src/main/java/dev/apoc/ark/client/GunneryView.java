package dev.apoc.ark.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.client.TerrainClient;
import java.util.Arrays;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import dev.apoc.map.client.MapShading;
import org.joml.Matrix4f;

/** Perspective sight over the surveyed world. One local camera; its centre ray, terrain and contacts
 * all use the same projection. No player teleport, dimension switch or second world renderer. */
final class GunneryView {
    final LandingArea area;
    final BridgeRelief overview;
    private final ShardPos first;
    private final int columns;
    private final TerrainTile[] tiles;
    private final float[] sx = new float[2 * 256], sy = new float[2 * 256], depth = new float[2 * 256];
    private final int[] colour = new int[2 * 256], height = new int[2 * 256];
    private final long[] checked;
    private double originX, originZ;
    private float sin, cos, tilt, lift, focal;
    private int cx, cy, lod = -1;
    private long tick;
    float distance = 24;
    double focusX, focusZ;
    final SightCamera camera;
    int x, y, z;
    boolean ready;

    GunneryView(LandingArea area, BlockPos mount) {
        camera = new SightCamera(area, mount);
        this.area = area;
        overview = new BridgeRelief(area);
        originX = area.centerX() + .5;
        originZ = area.centerZ() + .5;
        first = ShardPos.ofBlock(area.minX(), area.minZ());
        ShardPos last = ShardPos.ofBlock(area.maxX(), area.maxZ());
        columns = last.x() - first.x() + 1;
        tiles = new TerrainTile[columns * (last.z() - first.z() + 1)];
        checked = new long[tiles.length];
        TerrainClient.refresh(area.surface());
    }

    void move(double right, double forward, float yaw, boolean fast) {
        double a = Math.toRadians(yaw);
        double rate = (fast ? 10 : Mth.clamp(distance * .024, .14, 5)) / Math.max(1, Math.hypot(right, forward));
        originX = Mth.clamp(originX + (-right * Math.cos(a) - forward * Math.sin(a)) * rate, area.minX() + .5 + sin * tilt * distance, area.maxX() + .5 + sin * tilt * distance);
        originZ = Mth.clamp(originZ + (forward * Math.cos(a) - right * Math.sin(a)) * rate, area.minZ() + .5 - cos * tilt * distance, area.maxZ() + .5 - cos * tilt * distance);
    }

    void zoom(double scroll) {
        float next = (float) Mth.clamp(distance * Math.pow(.82, scroll), 7, 360);
        originX += sin * tilt * (next - distance);
        originZ -= cos * tilt * (next - distance);
        distance = next;
    }

    /** Re-centre on the actual target block at the boundary; there is no unreachable strip at max pitch. */
    void aim(float yaw, float pitch, long now) {
        float a = yaw * Mth.DEG_TO_RAD, b = Mth.clamp(pitch, 36, 90) * Mth.DEG_TO_RAD;
        sin = Mth.sin(a);
        cos = Mth.cos(a);
        lift = Mth.sin(b);
        tilt = Mth.cos(b);
        tick = now;
        overview.refresh(now);
        int detail = distance > 205 ? 2 : distance > 105 ? 1 : 0;
        if (detail != lod) {
            lod = detail;
            Arrays.fill(tiles, null);
            Arrays.fill(checked, Long.MIN_VALUE / 2);
        }
        focusX = Mth.clamp(originX - sin * tilt * distance, area.minX() + .5, area.maxX() + .5);
        focusZ = Mth.clamp(originZ + cos * tilt * distance, area.minZ() + .5, area.maxZ() + .5);
        x = Mth.floor(focusX);
        z = Mth.floor(focusZ);
        TerrainTile t = tile(x, z);
        int step = TerrainTile.step(lod);
        int u = Math.floorMod(x, ShardPos.SIZE_BLOCKS) / step, v = Math.floorMod(z, ShardPos.SIZE_BLOCKS) / step;
        ready = t != null && t.known(u, v);
        y = ready ? t.height(u, v) : 64;
    }

    int sampleHeight(int x, int z, int fallback) {
        var t = tile(x, z);
        int step = TerrainTile.step(lod);
        int u = Math.floorMod(x, ShardPos.SIZE_BLOCKS) / step, v = Math.floorMod(z, ShardPos.SIZE_BLOCKS) / step;
        return t != null && t.known(u, v) ? t.height(u, v) : fallback;
    }

    private TerrainTile tile(int bx, int bz) {
        int index = (Math.floorDiv(bz, ShardPos.SIZE_BLOCKS) - first.z()) * columns + Math.floorDiv(bx, ShardPos.SIZE_BLOCKS) - first.x();
        if (tick - checked[index] >= 5 || tick < checked[index]) {
            ShardPos pos = ShardPos.ofBlock(bx, bz);
            tiles[index] = TerrainClient.tile(area.surface(), pos, lod);
            checked[index] = tick;
        }
        return tiles[index];
    }

    private float project(int i, float dx, float dy, float dz) {
        float along = -dx * sin + dz * cos;
        float d = distance + along * tilt - dy * lift;
        sx[i] = cx - focal * (dx * cos + dz * sin) / Math.max(d, 1);
        sy[i] = cy - focal * (along * lift + dy * tilt) / Math.max(d, 1);
        depth[i] = d;
        return d;
    }

    boolean contact(int bx, int by, int bz) {
        return area.contains(bx, bz) && worldPixel(bx + .5, by, bz + .5);
    }

    boolean offset(float dx, float dz) {
        return worldPixel(focusX + dx, y, focusZ + dz);
    }

    private boolean worldPixel(double px, double py, double pz) {
        if (!camera.live) return project(0, (float) (px - focusX), (float) (py - y), (float) (pz - focusZ)) > 1;
        var eye = camera.getPosition();
        double dx = px - eye.x, dy = py - eye.y, dz = pz - eye.z;
        double along = -dx * sin + dz * cos;
        double d = along * tilt - dy * lift;
        if (d < 1) return false;
        sx[0] = cx - (float) (focal * (dx * cos + dz * sin) / d);
        sy[0] = cy - (float) (focal * (along * lift + dy * tilt) / d);
        return true;
    }

    int pixelX() { return Math.round(sx[0]); }
    int pixelY() { return Math.round(sy[0]); }

    void draw(GuiGraphics g) {
        int width = g.guiWidth(), screenHeight = g.guiHeight();
        cx = width / 2;
        cy = screenHeight / 2;
        focal = screenHeight * .94f;
        int step = TerrainTile.step(lod);
        int reach = Math.min(123, Mth.ceil(distance * 2.15f / step));
        int left = Math.max(area.minX(), Math.floorDiv(x, step) * step - reach * step), right = Math.min(area.maxX(), x + reach * step);
        int near = Math.max(area.minZ(), Math.floorDiv(z, step) * step - reach * step), far = Math.min(area.maxZ(), z + reach * step);
        Matrix4f matrix = g.pose().last().pose();
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        // Reuse two rows. The z-buffer hides the reverse slope of a ridge.
        for (int row = 0; ; row++) {
            int bz = Math.min(far, near + row * step);
            for (int col = 0; ; col++) {
                int bx = Math.min(right, left + col * step);
                int i = (row & 1) * 256 + col, prev = i ^ 256;
                TerrainTile t = tile(bx, bz);
                int u = Math.floorMod(bx, ShardPos.SIZE_BLOCKS) / step, v = Math.floorMod(bz, ShardPos.SIZE_BLOCKS) / step;
                height[i] = t != null ? t.height(u, v) : TerrainTile.UNKNOWN;
                if (height[i] != TerrainTile.UNKNOWN) {
                    project(i, (float) (bx + .5 - focusX), height[i] - y, (float) (bz + .5 - focusZ));
                    int base = MapShading.argb(t, u, v);
                    if (t.depth(u, v) > 0) {
                        int water = Math.min(22, t.depth(u, v));
                        base = (18 << 16) | (101 - water * 2) << 8 | (130 - water * 2);
                    }
                    int change = 0;
                    if (col != 0 && height[i - 1] != TerrainTile.UNKNOWN) change += height[i] - height[i - 1];
                    if (row != 0 && height[prev] != TerrainTile.UNKNOWN) change += height[i] - height[prev];
                    float shade = Mth.clamp(.87f + .074f * change / step, .56f, 1.23f);
                    int grey = ((base >> 16 & 255) + (base >> 8 & 255) + (base & 255)) / 3;
                    int r = Math.min(255, (int) (((base >> 16 & 255) * .51f + grey * .36f) * shade) + 7);
                    int green = Math.min(255, (int) (((base >> 8 & 255) * .65f + grey * .33f) * shade) + 11);
                    int blue = Math.min(255, (int) (((base & 255) * .61f + grey * .39f) * shade) + 15);
                    colour[i] = 0xff000000 | r << 16 | green << 8 | blue;
                    if (row > 0 && col > 0 && height[i - 1] != TerrainTile.UNKNOWN && height[prev] != TerrainTile.UNKNOWN
                            && height[prev - 1] != TerrainTile.UNKNOWN && visible(i, prev, width, screenHeight)) {
                        // Keep the native sample footprint crisp at high magnification.
                        int tint = colour[prev - 1];
                        vertex(out, matrix, prev - 1, tint);
                        vertex(out, matrix, i - 1, tint);
                        vertex(out, matrix, i, tint);
                        vertex(out, matrix, prev, tint);
                    }
                }
                if (bx == right) break;
            }
            if (bz == far) break;
        }
        g.flush();
    }

    private boolean visible(int i, int p, int w, int h) {
        if (Math.min(Math.min(depth[i], depth[p]), Math.min(depth[i - 1], depth[p - 1])) <= 1) return false;
        return !(outside(sx, i, p, w) || outside(sy, i, p, h));
    }

    private static boolean outside(float[] s, int i, int p, int limit) {
        return s[i] < 0 && s[p] < 0 && s[i - 1] < 0 && s[p - 1] < 0
                || s[i] > limit && s[p] > limit && s[i - 1] > limit && s[p - 1] > limit;
    }

    private void vertex(VertexConsumer out, Matrix4f m, int i, int tint) {
        out.addVertex(m, sx[i], sy[i], 8 + 130 / (1 + depth[i] / distance)).setColor(tint);
    }
}
