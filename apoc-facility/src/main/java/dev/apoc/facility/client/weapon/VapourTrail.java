package dev.apoc.facility.client.weapon;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.facility.weapon.BallTurretWeapon;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The white trail an AA round leaves: drawn out behind it as it flies, then left hanging in the air, where it swells,
 * bends, drifts and thins away over a few seconds. One ribbon through points along the round's way, turned about its
 * length to face the eye, soft at its edges ({@code particle/vapour_trail}).
 */
final class VapourTrail extends Particle {
    /** Its sprite, from the particle of that name. */
    static SpriteSet sprites;

    /** Blocks between its points, and at most so many of them. */
    private static final double STEP = 1.5;
    private static final int MOST = 128;
    /** Ticks each part of it hangs on once the round has gone by. */
    private static final int LIFE = 90;
    /** How wide it starts, in blocks; how wide it swells to, and how many ticks that mostly takes. */
    private static final double THIN = 0.1, WIDE = 1.1, SWELLING = 24;
    /** How far it bends at most, in blocks, and how many ticks that mostly takes; how fast its bends move along. */
    private static final double BEND = 1.4, BENDING = 40, WANDER = 0.012;
    /** How far it drifts a tick: on the air, which goes round once a day, and up, being warm. */
    private static final double DRIFT = 0.02, RISE = 0.006;
    /** How thick it is at first; it thins away as the square of the time it has left, more or less. */
    private static final float THICK = 0.68F, THINNING = 1.7F;
    /** Its colour: white, a shade cool. */
    private static final float R = 0.94F, G = 0.95F, B = 0.97F;
    /** Over how many blocks it comes up out of the muzzle; and fades, where it ends: hitting something, or flying on. */
    private static final double FROM_MUZZLE = 4, AT_A_HIT = 1.5, FLYING_ON = 30;

    /** Drawn with depth tested but not written, or its overlapping parts would cut each other off. */
    static final ParticleRenderType SOFT = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textures) {
            RenderSystem.depthMask(false);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public String toString() {
            return "apoc_facility:vapour_trail";
        }
    };

    private final Vec3 from, on, across, up, drift;
    private final double far, step;
    private final boolean hit;
    private final int count;
    /** Each point's own thickness, a little more or less, and its light. */
    private final float[] shade;
    private final int[] light;
    /** The waves it bends along: how many to a block, and where each starts. */
    private final double[] wave = new double[4], phase = new double[4];
    /** Where its points are this frame, from the eye; how wide and thick each is. */
    private final double[] x, y, z, width;
    private final float[] alpha;
    private final float u0, u1, v;

    /**
     * @param hit whether the round stopped at {@code to}, on something; else it flew on out of reach and the trail
     *            fades out there
     */
    VapourTrail(ClientLevel level, Vec3 from, Vec3 to, boolean hit) {
        super(level, from.x, from.y, from.z);
        this.from = from;
        this.far = from.distanceTo(to);
        this.on = to.subtract(from).normalize();
        this.hit = hit;
        // Two ways across it to bend in.
        Vec3 side = Math.abs(on.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        this.across = on.cross(side).normalize();
        this.up = across.cross(on).normalize();
        double wind = level.getGameTime() / 24000.0 * Math.PI * 2;
        this.drift = new Vec3(Math.cos(wind) * DRIFT, RISE, Math.sin(wind) * DRIFT);
        this.count = Math.max(2, Math.min(MOST, (int) Math.ceil(far / STEP)) + 1);
        this.step = far / (count - 1);
        RandomSource random = level.getRandom();
        // Long slow bends, and shorter ones on them: 10 to 20 blocks, and 4 to 7.
        for (int i = 0; i < 4; i++) {
            double length = i % 2 == 0 ? 10 + random.nextDouble() * 10 : 4 + random.nextDouble() * 3;
            wave[i] = Math.PI * 2 / length;
            phase[i] = random.nextDouble() * Math.PI * 2;
        }
        shade = new float[count];
        light = new int[count];
        for (int i = 0; i < count; i++) {
            shade[i] = 0.8F + random.nextFloat() * 0.2F;
            light[i] = LevelRenderer.getLightColor(level, BlockPos.containing(from.add(on.scale(i * step))));
        }
        x = new double[count];
        y = new double[count];
        z = new double[count];
        width = new double[count];
        alpha = new float[count];
        TextureAtlasSprite sprite = sprites.get(random);
        u0 = sprite.getU0();
        u1 = sprite.getU1();
        v = (sprite.getV0() + sprite.getV1()) / 2;
        lifetime = (int) Math.ceil(far / BallTurretWeapon.ROUND_SPEED) + LIFE + 1;
        hasPhysics = false;
    }

    @Override
    public void tick() {
        if (age++ >= lifetime) remove();
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        double now = age + partialTick;
        Vec3 eye = camera.getPosition();
        int first = -1, last = -1;
        for (int i = 0; i < count; i++) {
            double along = i * step, old = now - along / BallTurretWeapon.ROUND_SPEED;
            if (old < 0) break; // the round has not got there yet
            last = i;
            if (old >= LIFE) continue;
            if (first < 0) first = i;
            double bent = BEND * (1 - Math.exp(-old / BENDING));
            double a = bent * (0.75 * Math.sin(wave[0] * along + phase[0] + WANDER * old) + 0.25 * Math.sin(wave[1] * along + phase[1]));
            double b = bent * (0.75 * Math.sin(wave[2] * along + phase[2] - WANDER * old) + 0.25 * Math.sin(wave[3] * along + phase[3]));
            x[i] = from.x + on.x * along + across.x * a + up.x * b + drift.x * old - eye.x;
            y[i] = from.y + on.y * along + across.y * a + up.y * b + drift.y * old - eye.y;
            z[i] = from.z + on.z * along + across.z * a + up.z * b + drift.z * old - eye.z;
            width[i] = THIN + (WIDE - THIN) * (1 - Math.exp(-old / SWELLING));
            float left = (float) (1 - old / LIFE);
            alpha[i] = THICK * shade[i] * (float) Math.pow(left, THINNING) * ends(along);
        }
        if (first < 0 || last - first < 1) return;
        double sx = 0, sy = 0, sz = 0;
        double[] side = new double[3];
        for (int i = first; i < last; i++) {
            // The first end's side, and then each next one's; turned to face the eye.
            if (i == first) {
                sideAt(i, first, last, side);
                sx = side[0];
                sy = side[1];
                sz = side[2];
            }
            sideAt(i + 1, first, last, side);
            if (alpha[i] > 0.004F || alpha[i + 1] > 0.004F) {
                double w0 = width[i] / 2, w1 = width[i + 1] / 2;
                corner(buffer, x[i] + sx * w0, y[i] + sy * w0, z[i] + sz * w0, u0, alpha[i], light[i]);
                corner(buffer, x[i] - sx * w0, y[i] - sy * w0, z[i] - sz * w0, u1, alpha[i], light[i]);
                corner(buffer, x[i + 1] - side[0] * w1, y[i + 1] - side[1] * w1, z[i + 1] - side[2] * w1, u1, alpha[i + 1], light[i + 1]);
                corner(buffer, x[i + 1] + side[0] * w1, y[i + 1] + side[1] * w1, z[i + 1] + side[2] * w1, u0, alpha[i + 1], light[i + 1]);
                // And the other way round: either may be its face.
                corner(buffer, x[i + 1] + side[0] * w1, y[i + 1] + side[1] * w1, z[i + 1] + side[2] * w1, u0, alpha[i + 1], light[i + 1]);
                corner(buffer, x[i + 1] - side[0] * w1, y[i + 1] - side[1] * w1, z[i + 1] - side[2] * w1, u1, alpha[i + 1], light[i + 1]);
                corner(buffer, x[i] - sx * w0, y[i] - sy * w0, z[i] - sz * w0, u1, alpha[i], light[i]);
                corner(buffer, x[i] + sx * w0, y[i] + sy * w0, z[i] + sz * w0, u0, alpha[i], light[i]);
            }
            sx = side[0];
            sy = side[1];
            sz = side[2];
        }
    }

    /** How much of it there is at {@code along}: it comes up out of the muzzle, and fades where it ends. */
    private float ends(double along) {
        double out = Mth.clamp(along / FROM_MUZZLE, 0, 1);
        double end = hit ? Mth.clamp((far - along) / AT_A_HIT, 0, 1) : Mth.clamp((far - along) / FLYING_ON, 0, 1);
        return (float) (out * out * (3 - 2 * out) * end);
    }

    /**
     * Which way across the ribbon is at point {@code i}, a unit vector into {@code out}: square to the way it goes there
     * and to the eye. Kept as it was where the two line up.
     */
    private void sideAt(int i, int first, int last, double[] out) {
        int a = Math.max(first, i - 1), b = Math.min(last, i + 1);
        double tx = x[b] - x[a], ty = y[b] - y[a], tz = z[b] - z[a];
        double cx = ty * z[i] - tz * y[i], cy = tz * x[i] - tx * z[i], cz = tx * y[i] - ty * x[i];
        double length = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (length < 1e-6) {
            if (out[0] == 0 && out[1] == 0 && out[2] == 0) {
                out[0] = across.x;
                out[1] = across.y;
                out[2] = across.z;
            }
            return;
        }
        out[0] = cx / length;
        out[1] = cy / length;
        out[2] = cz / length;
    }

    private void corner(VertexConsumer buffer, double x, double y, double z, float u, float alpha, int light) {
        buffer.addVertex((float) x, (float) y, (float) z).setUv(u, v).setColor(R, G, B, alpha).setLight(light);
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        double reach = BEND + WIDE + Math.max(Math.abs(drift.x), Math.abs(drift.z)) * LIFE + RISE * LIFE;
        return new AABB(from, from.add(on.scale(far))).inflate(reach + 1);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return SOFT;
    }
}
