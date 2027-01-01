package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Tide;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws a {@link HordeSea}: the nearest few of them with the infected's own body, all others as pictures of it
 * ({@link SeaSprites}), wherever the land of this client reaches. All through the game's own entity drawing, so a shader
 * pack lights them as it does every mob.
 */
public final class SeaRenderer extends EntityRenderer<HordeSea> {
    private static final ResourceLocation SHAMBLER = ApocMobs.id("shambler");
    private static final int STEPS = 16;
    /** Nearer than this they are drawn whole, but no more than so many; nearer than {@link #HIDDEN} not at all: there they are real. */
    private static final double WHOLE = 34, HIDDEN = 20;
    private static final int MOST_WHOLE = 24;
    /** Those further off than this cast no shadow where a shader pack has them cast any. */
    private static final float SHADOWS = 60;
    /** From here on each stands for a knot of five. */
    private static final float KNOTS = 66;
    /** How long one takes to fall and be gone, in ticks. */
    private static final int FALL = 9, GONE = 24;

    private final CrowdMesh[] walk, run, stand, outerWalk, outerRun, outerStand;
    private final Map<ResourceLocation, Look> looks = new HashMap<>();
    /** What this client knows of each sea beside what is sent: its ground, those falling, how far they have moved up. */
    private final Map<HordeSea, State> states = new WeakHashMap<>();
    private final Tide.One one = new Tide.One();
    /** Whether what is drawn now is the shadows: a shader pack's view for them is a kind of frustum of its own. */
    private boolean shadows;
    private final CrowdMesh.Scratch scratch = new CrowdMesh.Scratch();
    private final Vector3f corner = new Vector3f();
    private final Matrix4f matrix = new Matrix4f();

    public SeaRenderer(EntityRendererProvider.Context context) {
        super(context);
        SeaSprites.clear();
        InfectedModel model = new InfectedModel(context.bakeLayer(InfectedModel.LAYER)), outer = new InfectedModel(context.bakeLayer(InfectedModel.OUTER));
        walk = CrowdMesh.bake(model, InfectedAnimations.SHAMBLE, InfectedAnimations.IDLE, STEPS);
        run = CrowdMesh.bake(model, InfectedAnimations.RUN, null, STEPS);
        stand = CrowdMesh.bake(model, InfectedAnimations.IDLE, null, STEPS);
        outerWalk = CrowdMesh.bake(outer, InfectedAnimations.SHAMBLE, InfectedAnimations.IDLE, STEPS);
        outerRun = CrowdMesh.bake(outer, InfectedAnimations.RUN, null, STEPS);
        outerStand = CrowdMesh.bake(outer, InfectedAnimations.IDLE, null, STEPS);
    }

    /** One look of them: its textures, and its pictures once they are wanted. In a row of pictures: the walk, the run, standing. */
    private final class Look {
        final InfectedRenderer.Textures textures;
        final SeaSprites sprites, knots;
        int count;
        int[] at = new int[1024];

        Look(InfectedRenderer.Textures textures) {
            this.textures = textures;
            // Every other step will do from there.
            CrowdMesh[] poses = new CrowdMesh[3 * STEPS / 2];
            for (int i = 0; i < STEPS / 2; i++) {
                poses[i] = walk[2 * i];
                poses[STEPS / 2 + i] = run[2 * i];
                poses[STEPS + i] = stand[2 * i];
            }
            sprites = SeaSprites.one(poses, STEPS / 2, textures);
            knots = SeaSprites.knots(poses, STEPS / 2, textures);
        }

        void add(int k) {
            if (count == at.length) at = java.util.Arrays.copyOf(at, count * 2);
            at[count++] = k;
        }
    }

    private record Falling(float x, float y, float z, ResourceLocation look, int frame, long since) {}

    static final class State {
        final SeaGround ground = new SeaGround();
        final List<Falling> falling = new ArrayList<>();
        float moved = -1;
        long ticked = -1;
    }

    // Those to draw this pass, by number: where from the sea's own place, their light, pose and turn, how large a picture.
    private float[] x = new float[1024], y = x.clone(), z = x.clone(), turn = x.clone();
    private int[] light = new int[1024], frame = light.clone(), level = light.clone();

    @Override
    public ResourceLocation getTextureLocation(HordeSea sea) {
        return InfectedRenderer.Textures.of(SHAMBLER).skin();
    }

    @Override
    public boolean shouldRender(HordeSea sea, Frustum view, double cx, double cy, double cz) {
        shadows = view != null && view.getClass() != Frustum.class;
        return sea.ready();
    }

    private Look look(ResourceLocation id) {
        return looks.computeIfAbsent(id, k -> new Look(k == null ? InfectedRenderer.Textures.of(SHAMBLER) : InfectedRenderer.Textures.of(SHAMBLER, k)));
    }

    /** Once a tick, at the first drawing in it. */
    private State state(HordeSea sea) {
        State s = states.computeIfAbsent(sea, k -> new State());
        long now = sea.level().getGameTime();
        if (s.ticked == now) return s;
        s.ticked = now;
        s.ground.tick((ClientLevel) sea.level(), sea.getX(), sea.getZ());
        // They walk up into the gaps; they are not put there.
        s.moved = s.moved < 0 ? sea.lost() : s.moved + Mth.clamp(sea.lost() - s.moved, -2, 2 + (sea.lost() - s.moved) * 0.03F);
        s.falling.removeIf(f -> now - f.since > GONE);
        if (sea.onFall == null) sea.onFall = i -> fall(sea, s, i);
        return s;
    }

    private void fall(HordeSea sea, State s, int i) {
        sea.where(i, 0, s.moved, one);
        double wx = sea.getX() + one.x, wz = sea.getZ() + one.z;
        float h = s.ground.height(wx, wz);
        if (Float.isNaN(h) || s.falling.size() > 400) return;
        s.falling.add(new Falling((float) wx, h, (float) wz, sea.look(i), frame(sea, one), sea.level().getGameTime()));
    }

    private static int frame(HordeSea sea, Tide.One one) {
        return Math.min(STEPS - 1, (int) (one.step * STEPS)) + (!one.walking ? 2 * STEPS : sea.running() ? STEPS : 0);
    }

    @Override
    public void render(HordeSea sea, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int packed) {
        State s = state(sea);
        if (!s.ground.ready()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = entityRenderDispatcher.camera.getPosition();
        double sx = Mth.lerp(partial, sea.xOld, sea.getX()), sy = Mth.lerp(partial, sea.yOld, sea.getY()), sz = Mth.lerp(partial, sea.zOld, sea.getZ());
        float ex = (float) (eye.x - sx), ey = (float) (eye.y - sy), ez = (float) (eye.z - sz);
        // How many pixels high one is at one block's distance, and how wide the eye sees.
        double fov = mc.options.fov().get() * Mth.DEG_TO_RAD;
        float pixels = (float) (SeaSprites.HIGH * mc.getWindow().getHeight() / (2 * Math.tan(fov / 2)));
        float aspect = (float) mc.getWindow().getWidth() / mc.getWindow().getHeight(), half = (float) Math.tan(Math.min(1.45, fov * 0.6));
        float narrow = Mth.cos((float) Math.atan(half * Mth.sqrt(1 + aspect * aspect)));
        Vector3f ahead = entityRenderDispatcher.camera.getLookVector();
        looks.values().forEach(l -> l.count = 0);
        int n = 0, whole = 0, all = sea.count();
        for (int i = 0; i < all; i++) {
            if (!sea.has(i)) continue;
            sea.where(i, partial, s.moved, one);
            float dx = one.x - ex, dz = one.z - ez, flat = dx * dx + dz * dz;
            if (flat < HIDDEN * HIDDEN) continue;
            double wx = sx + one.x, wz = sz + one.z;
            float h = s.ground.height(wx, wz);
            if (Float.isNaN(h)) continue;
            float up = (float) (h - sy), dy = up + 1 - ey, far = Mth.sqrt(flat + dy * dy);
            if (shadows && far > SHADOWS) continue;
            if ((dx * ahead.x + dy * ahead.y + dz * ahead.z) < far * narrow - 2) continue;
            if (n == x.length) grow();
            x[n] = one.x;
            y[n] = up;
            z[n] = one.z;
            turn[n] = (180 - one.yaw) * Mth.DEG_TO_RAD;
            frame[n] = frame(sea, one);
            light[n] = s.ground.light(wx, wz);
            float tall = pixels / far;
            boolean near = far < WHOLE && whole < MOST_WHOLE;
            if (near) whole++;
            level[n] = near ? -1 : (tall > 42 ? 0 : tall > 19 ? 1 : 2) + (far > KNOTS ? SeaSprites.LEVELS : 0);
            look(sea.look(i)).add(n++);
        }
        PoseStack.Pose at = pose.last();
        matrix.set(at.pose());
        for (Look l : looks.values()) {
            if (l.count == 0) continue;
            if (whole > 0) whole(l, at, buffers);
            for (int of = 0; of < 2 * SeaSprites.LEVELS; of++) {
                SeaSprites from = of < SeaSprites.LEVELS ? l.sprites : l.knots;
                pictures(l, of, from, ex, ez, buffers.getBuffer(from.skin[of % SeaSprites.LEVELS]), false);
                if (!shadows) pictures(l, of, from, ex, ez, buffers.getBuffer(from.glow[of % SeaSprites.LEVELS]), true);
            }
        }
        for (Falling f : s.falling) fallen(f, sea.level().getGameTime() - f.since + partial, sx, sy, sz, ex, ez, buffers);
    }

    private void grow() {
        int to = x.length * 2;
        x = java.util.Arrays.copyOf(x, to);
        y = java.util.Arrays.copyOf(y, to);
        z = java.util.Arrays.copyOf(z, to);
        turn = java.util.Arrays.copyOf(turn, to);
        light = java.util.Arrays.copyOf(light, to);
        frame = java.util.Arrays.copyOf(frame, to);
        level = java.util.Arrays.copyOf(level, to);
    }

    private void whole(Look l, PoseStack.Pose at, MultiBufferSource buffers) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(l.textures.skin()));
        for (int k = 0; k < l.count; k++) whole(l.at[k], at, out, walk, run, stand, false);
        out = buffers.getBuffer(RenderType.entityCutoutNoCull(l.textures.outer()));
        for (int k = 0; k < l.count; k++) whole(l.at[k], at, out, outerWalk, outerRun, outerStand, false);
        if (shadows) return;
        out = buffers.getBuffer(RenderType.eyes(l.textures.glow()));
        for (int k = 0; k < l.count; k++) whole(l.at[k], at, out, walk, run, stand, true);
    }

    private void whole(int i, PoseStack.Pose at, VertexConsumer out, CrowdMesh[] walk, CrowdMesh[] run, CrowdMesh[] stand, boolean glow) {
        if (level[i] >= 0) return;
        CrowdMesh[] of = frame[i] < STEPS ? walk : frame[i] < 2 * STEPS ? run : stand;
        of[frame[i] % STEPS].draw(x[i], y[i], z[i], turn[i], light[i], at, out, glow, scratch);
    }

    /** Each stands up straight, its face to the eye, in the picture from that side. */
    private void pictures(Look l, int of, SeaSprites from, float ex, float ez, VertexConsumer out, boolean glow) {
        for (int k = 0; k < l.count; k++) {
            int i = l.at[k];
            if (level[i] != of) continue;
            float dx = ex - x[i], dz = ez - z[i], d = Mth.invSqrt(dx * dx + dz * dz);
            dx *= d;
            dz *= d;
            quad(from, out, x[i], y[i], z[i], dx, dz, 0, 1, 0, side(dx, dz, turn[i]), frame[i] / 2, light[i], glow);
        }
    }

    private static int side(float dx, float dz, float turn) {
        return Math.floorMod(Math.round(((float) Mth.atan2(dx, dz) - turn) * SeaSprites.SIDES / Mth.TWO_PI), SeaSprites.SIDES);
    }

    /** One picture, its foot at x, y, z; dx, dz is the way to the eye, and up the way its head is. */
    private void quad(SeaSprites sprites, VertexConsumer out, float x, float y, float z, float dx, float dz, float ux, float uy, float uz, int side, int frame, int light, boolean glow) {
        float w = sprites.wide / 2, rx = dz * w, rz = -dx * w, lo = -SeaSprites.BELOW, hi = SeaSprites.HIGH - SeaSprites.BELOW;
        float u0 = sprites.u(side, false), u1 = sprites.u(side, true), v0 = sprites.v(frame, true), v1 = sprites.v(frame, false);
        corner(out, x - rx + ux * lo, y + uy * lo, z - rz + uz * lo, u0, v1, light, glow);
        corner(out, x + rx + ux * lo, y + uy * lo, z + rz + uz * lo, u1, v1, light, glow);
        corner(out, x + rx + ux * hi, y + uy * hi, z + rz + uz * hi, u1, v0, light, glow);
        corner(out, x - rx + ux * hi, y + uy * hi, z - rz + uz * hi, u0, v0, light, glow);
    }

    private static final int SHINE = CoreGlowLayer.grey(0.36F);

    private void corner(VertexConsumer out, float x, float y, float z, float u, float v, int light, boolean glow) {
        matrix.transformPosition(x, y, z, corner);
        out.addVertex(corner.x, corner.y, corner.z, glow ? SHINE : -1, u, v, OverlayTexture.NO_OVERLAY, glow ? LightTexture.FULL_BRIGHT : light, 0, 1, 0);
    }

    /** Over backwards, and then into the ground. */
    private void fallen(Falling f, float age, double sx, double sy, double sz, float ex, float ez, MultiBufferSource buffers) {
        Look l = look(f.look);
        float x = (float) (f.x - sx), y = (float) (f.y - sy), z = (float) (f.z - sz), dx = ex - x, dz = ez - z, d = Mth.invSqrt(dx * dx + dz * dz);
        dx *= d;
        dz *= d;
        float over = Math.min(1, age / FALL), angle = over * over * Mth.HALF_PI * 0.95F;
        y -= Math.max(0, age - FALL) / (GONE - FALL) * 0.5F;
        quad(l.sprites, buffers.getBuffer(l.sprites.skin[1]), x, y, z, dx, dz, -dx * Mth.sin(angle), Mth.cos(angle), -dz * Mth.sin(angle), 0, f.frame / 2, LightTexture.pack(0, 15), false);
    }
}
