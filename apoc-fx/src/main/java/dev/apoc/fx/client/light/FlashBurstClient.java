package dev.apoc.fx.client.light;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.apoc.fx.client.FxClock;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import java.nio.ByteBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Transient world-space whitish area illumination bursts (e.g. flashbang detonations). Each burst runs a single instant
 * {@code 32x32x32} block-light BFS flood centered on the blast so light fills the room and spills out doorways without
 * bleeding through solid walls, then fades smoothly to zero over {@code 0.2–0.3 s} (4–6 ticks) on {@link FxClock}.
 */
public final class FlashBurstClient {
    public static final int MAX_BURSTS = 4;
    static final int SPAN = 32;
    static final int HALF = SPAN / 2;
    static final int GRID_HEIGHT = SPAN * SPAN;
    /**
     * A burst within this many ticks of the last one at the same location joins its steady glow instead of flashing
     * again, so sharp peaks there are at least this far apart (2.5 Hz max, strictly under 3 Hz).
     */
    public static final double MIN_REIGNITE_TICKS = 8.0;
    private static final double COALESCE_DIST_SQ = 3.5 * 3.5;

    /** Pure-Java burst timeline & photosensitivity coalescer so unit tests can verify envelopes without OpenGL. */
    public static final class Timeline {
        public static final class Slot {
            public boolean active;
            public double x, y, z;
            public int originX, originY, originZ;
            public float radius;
            public float intensity;
            public float startPower;
            /** Where a coalesced glow rises from: the light already there when the pop came. */
            public float rampFrom;
            public double startTick;
            public double lastPeakTick = Double.NEGATIVE_INFINITY;
            /** The last burst here, sharp or coalesced: pops closer than {@link #MIN_REIGNITE_TICKS} keep one glow. */
            public double lastPopTick = Double.NEGATIVE_INFINITY;
            public double endTick;
            public boolean plateau;
            public boolean dirtyFlood;

            public float power(double now) {
                if (!active) return 0f;
                double age = now - startTick;
                if (age < 0.0 || now >= endTick) return 0f;
                if (plateau) {
                    // Coalesced rapid sub-bang (e.g. 9-Bang every 6t): one steady glow that rises from the light already
                    // there and holds until the next pop is due, fading only after the last, so the area never drops to
                    // dark and lights up again between pops (never strobing > 3 Hz).
                    float ramp = age < 1.0 ? smooth((float) age) : 1f;
                    float level = rampFrom + (startPower - rampFrom) * ramp;
                    double holdEnd = startTick + MIN_REIGNITE_TICKS;
                    if (now < holdEnd) return level;
                    return level * (1f - smooth((float) ((now - holdEnd) / Math.max(1.0, endTick - holdEnd))));
                }
                double dur = Math.max(1.0, endTick - startTick);
                float u = (float) Math.clamp(age / dur, 0.0, 1.0);
                float rise = age < 0.35 ? smooth((float) (age / 0.35)) : 1f;
                float decay = (1f - u) * (1f - u);
                return intensity * rise * decay;
            }

            void expire() {
                active = false;
                dirtyFlood = false;
            }

            void reset() {
                active = false;
                dirtyFlood = false;
                lastPeakTick = Double.NEGATIVE_INFINITY;
                lastPopTick = Double.NEGATIVE_INFINITY;
            }
        }

        private final Slot[] slots = new Slot[MAX_BURSTS];

        public Timeline() {
            for (int i = 0; i < MAX_BURSTS; i++) slots[i] = new Slot();
        }

        /**
         * Registers a burst at {@code now}; returns the slot index (0..MAX_BURSTS-1) or {@code -1} if suppressed.
         * Rapid bursts within 3.5 blocks faster than {@link #MIN_REIGNITE_TICKS} coalesce into a steady plateau so
         * brightness alternations stay strictly below 3 Hz.
         */
        public int add(double x, double y, double z, float radius, float intensity, int durationTicks, double now,
                       boolean hideLightningFlash) {
            if (hideLightningFlash || durationTicks < 1 || radius <= 0f || intensity <= 0f) return -1;
            prune(now);

            int bx = Mth.floor(x), by = Mth.floor(y), bz = Mth.floor(z);
            int coalesceIdx = -1;
            for (int i = 0; i < MAX_BURSTS; i++) {
                Slot s = slots[i];
                boolean recentPop = now >= s.lastPopTick && (now - s.lastPopTick) < MIN_REIGNITE_TICKS;
                if (!s.active && !recentPop) continue;
                double dx = s.x - x, dy = s.y - y, dz = s.z - z;
                if (dx * dx + dy * dy + dz * dz <= COALESCE_DIST_SQ) {
                    coalesceIdx = i;
                    break;
                }
            }

            if (coalesceIdx >= 0) {
                Slot s = slots[coalesceIdx];
                boolean movedBlock = !s.active || s.originX != bx || s.originY != by || s.originZ != bz;
                float cur = s.active ? s.power(now) : 0f;
                s.active = true;
                s.x = x;
                s.y = y;
                s.z = z;
                s.radius = Math.max(s.radius, radius);
                if (now >= s.lastPopTick && now - s.lastPopTick < MIN_REIGNITE_TICKS) {
                    s.rampFrom = cur;
                    s.startPower = Math.max(cur, intensity * 0.62f);
                    s.intensity = Math.max(s.intensity, intensity);
                    s.startTick = now;
                    s.endTick = Math.max(s.endTick, now + MIN_REIGNITE_TICKS + durationTicks);
                    s.plateau = true;
                } else {
                    s.intensity = intensity;
                    s.startPower = intensity;
                    s.startTick = now;
                    s.lastPeakTick = now;
                    s.endTick = now + durationTicks;
                    s.plateau = false;
                }
                s.lastPopTick = now;
                if (movedBlock) {
                    s.originX = bx;
                    s.originY = by;
                    s.originZ = bz;
                    s.dirtyFlood = true;
                }
                return coalesceIdx;
            }

            int pick = -1;
            double earliestEnd = Double.POSITIVE_INFINITY;
            for (int i = 0; i < MAX_BURSTS; i++) {
                if (!slots[i].active) {
                    pick = i;
                    break;
                }
                if (slots[i].endTick < earliestEnd) {
                    earliestEnd = slots[i].endTick;
                    pick = i;
                }
            }
            Slot s = slots[pick];
            s.active = true;
            s.x = x;
            s.y = y;
            s.z = z;
            s.originX = bx;
            s.originY = by;
            s.originZ = bz;
            s.radius = radius;
            s.intensity = intensity;
            s.startPower = intensity;
            s.startTick = now;
            s.lastPeakTick = now;
            s.lastPopTick = now;
            s.endTick = now + durationTicks;
            s.plateau = false;
            s.dirtyFlood = true;
            return pick;
        }

        public boolean prune(double now) {
            boolean any = false;
            for (Slot s : slots) {
                if (s.active && now >= s.endTick) s.expire();
                if (s.active) any = true;
            }
            return any;
        }

        public Slot slot(int i) {
            return slots[i];
        }

        public void clear() {
            for (Slot s : slots) s.reset();
        }

        private static float smooth(float x) {
            x = Math.clamp(x, 0f, 1f);
            return x * x * (3f - 2f * x);
        }
    }

    private static final Timeline TIMELINE = new Timeline();
    private static @Nullable ByteBuffer gridBytes;
    private static int gridTexture = -1;
    private static boolean textureDirty;

    private FlashBurstClient() {}

    /** Adds a transient world-space flash burst on the client and floods its local 32x32x32 light visibility grid. */
    public static void add(double x, double y, double z, float radius, float intensity, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean hide = mc.options != null && mc.options.hideLightningFlash().get();
        int slotIdx = TIMELINE.add(x, y, z, radius, intensity, durationTicks, FxClock.now(), hide);
        if (slotIdx < 0) return;
        Timeline.Slot slot = TIMELINE.slot(slotIdx);
        if (slot.dirtyFlood) {
            fillFlood(mc.level, slotIdx, new BlockPos(slot.originX, slot.originY, slot.originZ),
                    Mth.clamp(Mth.ceil(slot.radius), 4, 15));
            slot.dirtyFlood = false;
            textureDirty = true;
        }
    }

    /** Clears every active burst (logout, login, respawn, dimension change, scene reset). */
    public static void clear() {
        TIMELINE.clear();
    }

    /** Before each frame: prunes expired bursts and reports whether any remain to draw. */
    public static boolean frame() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        return TIMELINE.prune(FxClock.now());
    }

    public static void draw(RenderTarget main, RenderTarget copy, RenderTarget depth, RenderTarget near, Matrix4f invViewProj) {
        ShaderInstance sh = LocalLightShaders.flashBurst;
        Minecraft mc = Minecraft.getInstance();
        if (sh == null || mc.level == null) return;
        double now = FxClock.now();
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();

        float[] centers = new float[MAX_BURSTS * 4];
        float[] origins = new float[MAX_BURSTS * 4];
        int activeCount = 0;
        for (int i = 0; i < MAX_BURSTS; i++) {
            Timeline.Slot s = TIMELINE.slot(i);
            float power = s.power(now);
            if (!s.active || power <= 1.0e-4f) continue;
            int base = i * 4;
            centers[base] = (float) (s.x - cam.x);
            centers[base + 1] = (float) (s.y - cam.y);
            centers[base + 2] = (float) (s.z - cam.z);
            centers[base + 3] = s.radius;

            origins[base] = (float) ((s.originX - HALF) - cam.x);
            origins[base + 1] = (float) ((s.originY - HALF) - cam.y);
            origins[base + 2] = (float) ((s.originZ - HALF) - cam.z);
            origins[base + 3] = power;
            activeCount++;
        }
        if (activeCount == 0) return;

        int tex = gridTexture();
        FxPasses.blit(main, copy, GL11.GL_NEAREST);
        sh.setSampler("DiffuseSampler", copy.getColorTextureId());
        sh.setSampler("DepthSampler", depth.getDepthTextureId());
        sh.setSampler("NearSampler", near.getDepthTextureId());
        sh.setSampler("BurstGridSampler", tex);
        sh.safeGetUniform("InvViewProjMat").set(invViewProj);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("NearHand").set(AtmosphereRenderer.NEAR_HAND);
        for (int i = 0; i < MAX_BURSTS; i++) {
            int base = i * 4;
            sh.safeGetUniform("BurstCenter" + i).set(centers[base], centers[base + 1], centers[base + 2], centers[base + 3]);
            sh.safeGetUniform("BurstOrigin" + i).set(origins[base], origins[base + 1], origins[base + 2], origins[base + 3]);
        }
        FxPasses.quad(sh, main);
    }

    /** Instant 32x32x32 block-light BFS centered at {@code origin}, written into RGBA channel {@code slot}. */
    private static void fillFlood(ClientLevel level, int slot, BlockPos origin, int reach) {
        if (gridBytes == null) {
            gridBytes = MemoryUtil.memAlloc(SPAN * GRID_HEIGHT * 4);
            MemoryUtil.memSet(gridBytes, 0);
        }
        byte[] lit = new byte[SPAN * SPAN * SPAN];
        IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
        int start = (HALF * SPAN + HALF) * SPAN + HALF;
        lit[start] = (byte) reach;
        queue.enqueue(start);

        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        // If the blast sits right inside a non-air edge block, also seed immediate transparent neighbours.
        if (level.getBlockState(origin).getLightBlock(level, origin) >= 15) {
            for (Direction way : Direction.values()) {
                int nx = HALF + way.getStepX(), ny = HALF + way.getStepY(), nz = HALF + way.getStepZ();
                at.set(origin.getX() + way.getStepX(), origin.getY() + way.getStepY(), origin.getZ() + way.getStepZ());
                if (level.getBlockState(at).getLightBlock(level, at) < 15) {
                    int idx = (ny * SPAN + nz) * SPAN + nx;
                    lit[idx] = (byte) Math.max(1, reach - 1);
                    queue.enqueue(idx);
                }
            }
        }

        while (!queue.isEmpty()) {
            int cell = queue.dequeueInt();
            int light = lit[cell];
            int cx = cell % SPAN;
            int cz = (cell / SPAN) % SPAN;
            int cy = cell / (SPAN * SPAN);
            for (Direction way : Direction.values()) {
                int nx = cx + way.getStepX();
                int nz = cz + way.getStepZ();
                int ny = cy + way.getStepY();
                if (nx < 0 || ny < 0 || nz < 0 || nx >= SPAN || ny >= SPAN || nz >= SPAN) continue;
                int beside = (ny * SPAN + nz) * SPAN + nx;
                if (lit[beside] >= light - 1) continue;
                at.set(origin.getX() + nx - HALF, origin.getY() + ny - HALF, origin.getZ() + nz - HALF);
                int left = light - Math.max(1, level.getBlockState(at).getLightBlock(level, at));
                if (left <= lit[beside]) continue;
                lit[beside] = (byte) left;
                queue.enqueue(beside);
            }
        }

        for (int cy = 0; cy < SPAN; cy++) {
            for (int cz = 0; cz < SPAN; cz++) {
                int rowBase = ((cy * SPAN + cz) * SPAN) * 4;
                int litBase = (cy * SPAN + cz) * SPAN;
                for (int cx = 0; cx < SPAN; cx++) {
                    int v = Math.min(255, (lit[litBase + cx] & 0xFF) * 17);
                    gridBytes.put(rowBase + cx * 4 + slot, (byte) v);
                }
            }
        }
    }

    private static int gridTexture() {
        if (gridTexture < 0) {
            gridTexture = TextureUtil.generateTextureId();
            LightField.plain(gridTexture);
            textureDirty = true;
        }
        if (textureDirty && gridBytes != null) {
            textureDirty = false;
            LightField.upload(gridTexture, GL30.GL_RGBA8, SPAN, GRID_HEIGHT, GL11.GL_UNSIGNED_BYTE, gridBytes);
        }
        return gridTexture;
    }
}
