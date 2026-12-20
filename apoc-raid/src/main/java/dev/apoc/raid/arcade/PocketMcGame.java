package dev.apoc.raid.arcade;

import java.util.Arrays;

/**
 * Self-contained 2009 Classic/Alpha-inspired two-block pocket voxel engine ("MyCraft 0.0.11a") for "The World" PSP
 * handheld console. Runs 100% client-side with zero server tick cost and serializes its entire 12x8x12 world into
 * exactly 288 bytes (2 bits per cell).
 */
public final class PocketMcGame {
    public static final int SX = 12;
    public static final int SY = 8;
    public static final int SZ = 12;
    public static final int CELLS = SX * SY * SZ;
    public static final int PACKED_BYTES = CELLS / 4; // 288 bytes

    public static final byte AIR = 0;
    public static final byte GRASS = 1;
    public static final byte COBBLE = 2;

    private final byte[] blocks = new byte[CELLS];

    public double px = 6.0;
    public double py = 3.0;
    public double pz = 9.0;
    public double vy = 0.0;
    public double yaw = Math.PI; // looking toward -Z across the island
    public double pitch = -0.18;
    public boolean onGround = true;
    public byte selected = GRASS;

    private static final double EYE_HEIGHT = 1.35;
    private static final double HALF_W = 0.25;
    private static final double PLAYER_H = 1.65;

    /** Result of a 3D DDA block raycast: hit block coords and adjacent placement coords. */
    public record Hit(int bx, int by, int bz, int nx, int ny, int nz, byte block) {}

    public PocketMcGame() {
        resetIsland();
    }

    public PocketMcGame(byte[] packed) {
        if (packed == null || packed.length != PACKED_BYTES) {
            resetIsland();
        } else {
            unpack(packed);
        }
    }

    /** Generates a nostalgic 2009 floating island of classic bright-green grass and cobblestone. */
    public void resetIsland() {
        Arrays.fill(blocks, AIR);
        for (int x = 1; x <= 10; x++) {
            for (int z = 1; z <= 10; z++) {
                set(x, 0, z, COBBLE);
                set(x, 1, z, COBBLE);
                set(x, 2, z, GRASS);
            }
        }
        // Small classic cobblestone ruin / starter hut corner so the scene immediately reads as 2009 Minecraft.
        for (int x = 3; x <= 5; x++) {
            set(x, 3, 3, COBBLE);
            set(x, 4, 3, COBBLE);
        }
        set(3, 3, 4, COBBLE);
        set(3, 4, 4, COBBLE);
        set(4, 3, 5, GRASS);
        set(8, 3, 4, GRASS);
        set(8, 3, 5, GRASS);
        set(9, 3, 4, COBBLE);
        resetPlayer();
    }

    public void resetPlayer() {
        px = 6.0;
        py = 3.05;
        pz = 8.8;
        vy = 0.0;
        yaw = Math.PI;
        pitch = -0.18;
        onGround = true;
    }

    public static boolean inBounds(int x, int y, int z) {
        return x >= 0 && x < SX && y >= 0 && y < SY && z >= 0 && z < SZ;
    }

    private static int idx(int x, int y, int z) {
        return (y * SZ + z) * SX + x;
    }

    public byte get(int x, int y, int z) {
        return inBounds(x, y, z) ? blocks[idx(x, y, z)] : AIR;
    }

    public void set(int x, int y, int z, byte type) {
        if (!inBounds(x, y, z)) return;
        blocks[idx(x, y, z)] = (type == GRASS || type == COBBLE) ? type : AIR;
    }

    /** Packs the 1152-cell grid into exactly 288 bytes (4 cells per byte). */
    public byte[] pack() {
        byte[] out = new byte[PACKED_BYTES];
        for (int i = 0; i < CELLS; i++) {
            int val = blocks[i] & 0x03;
            out[i >> 2] |= (byte) (val << ((i & 3) * 2));
        }
        return out;
    }

    public void unpack(byte[] data) {
        if (data == null || data.length != PACKED_BYTES) {
            resetIsland();
            return;
        }
        for (int i = 0; i < CELLS; i++) {
            int val = (data[i >> 2] >>> ((i & 3) * 2)) & 0x03;
            blocks[i] = (val == GRASS || val == COBBLE) ? (byte) val : AIR;
        }
    }

    public void turn(double dYaw, double dPitch) {
        yaw += dYaw;
        pitch = Math.max(-1.35, Math.min(1.35, pitch + dPitch));
    }

    /** Advances player physics one frame (~60Hz or ~20Hz scaled). */
    public void tickMove(double forward, double strafe, boolean jump, double dt) {
        double speed = 4.2 * dt;
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        double dx = (sin * forward + cos * strafe) * speed;
        double dz = (cos * forward - sin * strafe) * speed;

        if (!collides(px + dx, py, pz)) px += dx;
        if (!collides(px, py, pz + dz)) pz += dz;

        if (jump && onGround) {
            vy = 6.2;
            onGround = false;
        }
        vy -= 18.0 * dt;
        double nextY = py + vy * dt;
        if (collides(px, nextY, pz)) {
            if (vy < 0) {
                py = Math.floor(py) + 0.001;
                onGround = true;
            }
            vy = 0;
        } else {
            py = nextY;
            onGround = false;
        }
        if (py < -4.0) resetPlayer();
    }

    private boolean collides(double x, double y, double z) {
        int minX = (int) Math.floor(x - HALF_W);
        int maxX = (int) Math.floor(x + HALF_W);
        int minY = (int) Math.floor(y);
        int maxY = (int) Math.floor(y + PLAYER_H);
        int minZ = (int) Math.floor(z - HALF_W);
        int maxZ = (int) Math.floor(z + HALF_W);
        for (int bx = minX; bx <= maxX; bx++) {
            for (int by = minY; by <= maxY; by++) {
                for (int bz = minZ; bz <= maxZ; bz++) {
                    if (get(bx, by, bz) != AIR) return true;
                }
            }
        }
        return false;
    }

    private boolean overlapsPlayer(int bx, int by, int bz) {
        return px + HALF_W > bx && px - HALF_W < bx + 1.0
                && py + PLAYER_H > by && py < by + 1.0
                && pz + HALF_W > bz && pz - HALF_W < bz + 1.0;
    }

    /** 3D Amanatides-Woo DDA voxel raycast from the player's eyes. */
    public Hit raycast(double maxDist) {
        double ox = px, oy = py + EYE_HEIGHT, oz = pz;
        double cp = Math.cos(pitch);
        double dx = Math.sin(yaw) * cp;
        double dy = Math.sin(pitch);
        double dz = Math.cos(yaw) * cp;
        return castRay(ox, oy, oz, dx, dy, dz, maxDist);
    }

    private Hit castRay(double ox, double oy, double oz, double dx, double dy, double dz, double maxDist) {
        int x = (int) Math.floor(ox);
        int y = (int) Math.floor(oy);
        int z = (int) Math.floor(oz);
        int stepX = dx >= 0 ? 1 : -1;
        int stepY = dy >= 0 ? 1 : -1;
        int stepZ = dz >= 0 ? 1 : -1;
        double tDeltaX = Math.abs(dx) < 1e-9 ? 1e9 : Math.abs(1.0 / dx);
        double tDeltaY = Math.abs(dy) < 1e-9 ? 1e9 : Math.abs(1.0 / dy);
        double tDeltaZ = Math.abs(dz) < 1e-9 ? 1e9 : Math.abs(1.0 / dz);
        double tMaxX = Math.abs(dx) < 1e-9 ? 1e9 : ((stepX > 0 ? (x + 1 - ox) : (ox - x)) * tDeltaX);
        double tMaxY = Math.abs(dy) < 1e-9 ? 1e9 : ((stepY > 0 ? (y + 1 - oy) : (oy - y)) * tDeltaY);
        double tMaxZ = Math.abs(dz) < 1e-9 ? 1e9 : ((stepZ > 0 ? (z + 1 - oz) : (oz - z)) * tDeltaZ);

        int prevX = x, prevY = y, prevZ = z;
        double t = 0.0;
        for (int i = 0; i < 48 && t <= maxDist; i++) {
            byte b = get(x, y, z);
            if (b != AIR) {
                return new Hit(x, y, z, prevX, prevY, prevZ, b);
            }
            prevX = x;
            prevY = y;
            prevZ = z;
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                t = tMaxX;
                tMaxX += tDeltaX;
                x += stepX;
            } else if (tMaxY < tMaxZ) {
                t = tMaxY;
                tMaxY += tDeltaY;
                y += stepY;
            } else {
                t = tMaxZ;
                tMaxZ += tDeltaZ;
                z += stepZ;
            }
        }
        return null;
    }

    /** Left-click action: breaks the targeted block. */
    public boolean breakTarget() {
        Hit hit = raycast(5.5);
        if (hit == null) return false;
        set(hit.bx, hit.by, hit.bz, AIR);
        return true;
    }

    /** Right-click action: places the selected block on the targeted face. */
    public boolean placeTarget() {
        Hit hit = raycast(5.5);
        if (hit == null || !inBounds(hit.nx, hit.ny, hit.nz)) return false;
        if (get(hit.nx, hit.ny, hit.nz) != AIR) return false;
        if (overlapsPlayer(hit.nx, hit.ny, hit.nz)) return false;
        set(hit.nx, hit.ny, hit.nz, selected);
        return true;
    }

    /**
     * Renders the pocket world into an ABGR pixel buffer ({@code 0xFFBBGGRR} matching MC {@code NativeImage.setPixelRGBA}).
     */
    public void renderAbgr(int[] abgr, int w, int h) {
        double ox = px, oy = py + EYE_HEIGHT, oz = pz;
        double cp = Math.cos(pitch), sp = Math.sin(pitch);
        double cy = Math.cos(yaw), sy = Math.sin(yaw);
        // Basis vectors: forward (fx,fy,fz), right (rx,0,rz), up (ux,uy,uz)
        double fx = sy * cp, fy = sp, fz = cy * cp;
        double rx = cy, rz = -sy;
        double ux = -sy * sp, uy = cp, uz = -cy * sp;
        double aspect = (double) w / h;
        double fov = 0.72;

        Hit selectedHit = raycast(5.5);

        for (int pyIdx = 0; pyIdx < h; pyIdx++) {
            double ny = (1.0 - 2.0 * (pyIdx + 0.5) / h) * fov;
            int skyR = (int) (125 + 60 * (pyIdx / (double) h));
            int skyG = (int) (182 + 45 * (pyIdx / (double) h));
            int skyB = 255;
            int skyCol = abgr(skyR, skyG, skyB);

            for (int pxIdx = 0; pxIdx < w; pxIdx++) {
                double nx = (2.0 * (pxIdx + 0.5) / w - 1.0) * fov * aspect;
                double dx = fx + rx * nx + ux * ny;
                double dy = fy + uy * ny;
                double dz = fz + rz * nx + uz * ny;
                double invLen = 1.0 / Math.sqrt(dx * dx + dy * dy + dz * dz);
                dx *= invLen;
                dy *= invLen;
                dz *= invLen;

                abgr[pyIdx * w + pxIdx] = tracePixel(ox, oy, oz, dx, dy, dz, selectedHit, skyCol);
            }
        }

        // Crisp center crosshair (+)
        int cx = w / 2, cyPx = h / 2;
        int white = abgr(255, 255, 255);
        for (int d = -3; d <= 3; d++) {
            if (cx + d >= 0 && cx + d < w) abgr[cyPx * w + (cx + d)] = white;
            if (cyPx + d >= 0 && cyPx + d < h) abgr[(cyPx + d) * w + cx] = white;
        }
    }

    private int tracePixel(double ox, double oy, double oz, double dx, double dy, double dz, Hit selectedHit, int skyCol) {
        int x = (int) Math.floor(ox);
        int y = (int) Math.floor(oy);
        int z = (int) Math.floor(oz);
        int stepX = dx >= 0 ? 1 : -1;
        int stepY = dy >= 0 ? 1 : -1;
        int stepZ = dz >= 0 ? 1 : -1;
        double tDeltaX = Math.abs(dx) < 1e-9 ? 1e9 : Math.abs(1.0 / dx);
        double tDeltaY = Math.abs(dy) < 1e-9 ? 1e9 : Math.abs(1.0 / dy);
        double tDeltaZ = Math.abs(dz) < 1e-9 ? 1e9 : Math.abs(1.0 / dz);
        double tMaxX = Math.abs(dx) < 1e-9 ? 1e9 : ((stepX > 0 ? (x + 1 - ox) : (ox - x)) * tDeltaX);
        double tMaxY = Math.abs(dy) < 1e-9 ? 1e9 : ((stepY > 0 ? (y + 1 - oy) : (oy - y)) * tDeltaY);
        double tMaxZ = Math.abs(dz) < 1e-9 ? 1e9 : ((stepZ > 0 ? (z + 1 - oz) : (oz - z)) * tDeltaZ);

        double t = 0.0;
        int face = 1; // 0=X, 1=Y, 2=Z
        for (int i = 0; i < 36 && t < 24.0; i++) {
            byte b = get(x, y, z);
            if (b != AIR) {
                double hx = ox + dx * t - x;
                double hy = oy + dy * t - y;
                double hz = oz + dz * t - z;
                double u = face == 0 ? hz : hx;
                double v = face == 1 ? hz : (1.0 - hy);
                int iu = Math.max(0, Math.min(7, (int) (u * 8.0)));
                int iv = Math.max(0, Math.min(7, (int) (v * 8.0)));

                boolean isTarget = selectedHit != null && selectedHit.bx == x && selectedHit.by == y && selectedHit.bz == z;
                if (isTarget && (u < 0.05 || u > 0.95 || v < 0.05 || v > 0.95)) {
                    return abgr(255, 255, 240);
                }

                double shade = face == 1 ? (dy < 0 ? 1.0 : 0.55) : (face == 2 ? 0.84 : 0.70);
                return sampleTex(b, face, dy < 0, iu, iv, shade);
            }
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                t = tMaxX;
                tMaxX += tDeltaX;
                x += stepX;
                face = 0;
            } else if (tMaxY < tMaxZ) {
                t = tMaxY;
                tMaxY += tDeltaY;
                y += stepY;
                face = 1;
            } else {
                t = tMaxZ;
                tMaxZ += tDeltaZ;
                z += stepZ;
                face = 2;
            }
        }
        return skyCol;
    }

    private static int sampleTex(byte block, int face, boolean topFace, int u, int v, double shade) {
        int hash = ((u * 73856093) ^ (v * 19349663)) & 7;
        int r, g, b;
        if (block == GRASS) {
            if (face == 1 && topFace) {
                // Classic 2009 vibrant Alpha green grass top
                r = 76 + hash * 4;
                g = 186 + hash * 6;
                b = 46 + hash * 3;
            } else if (face != 1 && (v < 2 || (v == 2 && (u + hash) % 3 == 0))) {
                r = 72 + hash * 4;
                g = 178 + hash * 5;
                b = 42 + hash * 3;
            } else {
                // Classic brown dirt
                r = 132 + hash * 4;
                g = 92 + hash * 3;
                b = 58 + hash * 2;
            }
        } else {
            // Classic high-contrast cobblestone mortar/stone patches
            boolean mortar = (v == 0 || v == 4 || (u == 0 && v < 4) || (u == 4 && v >= 4));
            int tone = mortar ? 74 : (120 + hash * 7);
            r = tone;
            g = tone;
            b = tone + 3;
        }
        return abgr((int) (r * shade), (int) (g * shade), (int) (b * shade));
    }

    private static int abgr(int r, int g, int b) {
        int cr = Math.max(0, Math.min(255, r));
        int cg = Math.max(0, Math.min(255, g));
        int cb = Math.max(0, Math.min(255, b));
        return (0xFF << 24) | (cb << 16) | (cg << 8) | cr;
    }
}
