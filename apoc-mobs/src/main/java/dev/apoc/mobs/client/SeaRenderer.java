package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Tide;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws a {@link HordeSea}: the nearest few of them with the infected's own body, all others as pictures of it
 * ({@link SeaSprites}), wherever the land of this client reaches, from right behind the real ones to the horizon. All
 * through the game's own entity drawing, so a shader pack lights them as it does every mob.
 */
public final class SeaRenderer extends EntityRenderer<HordeSea> {
    private static final ResourceLocation SHAMBLER = ApocMobs.id("shambler"), RUNNER = ApocMobs.id("runner");
    private static final int STEPS = 16;
    /** Nearer than this they are drawn whole, but no more than so many. */
    private static final double WHOLE = 26;
    private static final int MOST_WHOLE = 24;
    /** From here on each picture is of two, of three, of five: there are fewer of them on a block the further back they are, and it is not to be seen. */
    private static final float[] KNOTS = {52, 80, 112};
    /** From how far above the pictures are made, in radians, and from where on the next will do better. */
    private static final float[] DOWN = {0, 0.5F, 1}, LOOKS_DOWN = {0.25F, 0.75F};
    /** Those further off than this cast no shadow where a shader pack has them cast any. */
    private static final float SHADOWS = 32;
    /** How long one takes to fall and be gone, in ticks. */
    private static final int FALL = 9, GONE = 24;

    /** By gait: one round of it, and of what is worn over it. */
    private final CrowdMesh[][] body, outer;
    private final Map<ResourceLocation, Look> looks = new HashMap<>();
    private final Look runner;
    /** What this client knows of each sea beside what is sent: its ground, those falling, how far they have moved up. */
    private final Map<HordeSea, State> states = new WeakHashMap<>();
    private final Tide.One one = new Tide.One();
    /** Whether what is drawn now is the shadows, which a shader pack's view for them, a kind of frustum of its own, tells; and whether there is such a pack. */
    private boolean shadows;
    private long shaded = Long.MIN_VALUE;
    private boolean lit;
    private final CrowdMesh.Scratch scratch = new CrowdMesh.Scratch();
    private final Vector3f corner = new Vector3f();
    private final Matrix4f matrix = new Matrix4f();

    public SeaRenderer(EntityRendererProvider.Context context) {
        super(context);
        SeaSprites.clear();
        body = gaits(new InfectedModel(context.bakeLayer(InfectedModel.LAYER)));
        outer = gaits(new InfectedModel(context.bakeLayer(InfectedModel.OUTER)));
        runner = new Look(InfectedRenderer.Textures.of(RUNNER));
    }

    private static CrowdMesh[][] gaits(InfectedModel model) {
        CrowdMesh[][] all = new CrowdMesh[Tide.Gait.values().length][];
        all[Tide.Gait.STAND.ordinal()] = CrowdMesh.bake(model, InfectedAnimations.IDLE, null, STEPS);
        all[Tide.Gait.WALK.ordinal()] = CrowdMesh.bake(model, InfectedAnimations.SHAMBLE, InfectedAnimations.IDLE, STEPS);
        all[Tide.Gait.RUN.ordinal()] = CrowdMesh.bake(model, InfectedAnimations.RUN, null, STEPS);
        return all;
    }

    /** One look of them: its textures, and its pictures once they are wanted. */
    private final class Look {
        final InfectedRenderer.Textures textures;
        private final Map<Integer, SeaSprites> sprites = new HashMap<>();
        int count;
        int[] at = new int[1024];

        Look(InfectedRenderer.Textures textures) {
            this.textures = textures;
        }

        /** Of a few together there are none but from level: they are too far off for anything else. */
        SeaSprites of(int gait, int few, int down) {
            return sprites.computeIfAbsent(gait << 8 | few << 4 | down, k -> new SeaSprites(half(body[gait], gait), half(outer[gait], gait),
                    new SeaSprites.Layers(textures.skin(), textures.outer(), textures.glow()), few, DOWN[down]));
        }

        /** Every other step will do for those that stand, or are far off. */
        private static CrowdMesh[] half(CrowdMesh[] all, int gait) {
            if (gait != Tide.Gait.STAND.ordinal()) return all;
            CrowdMesh[] some = new CrowdMesh[all.length / 2];
            for (int i = 0; i < some.length; i++) some[i] = all[2 * i];
            return some;
        }

        void add(int k) {
            if (count == at.length) at = Arrays.copyOf(at, count * 2);
            at[count++] = k;
        }
    }

    private record Falling(float x, float y, float z, Look look, int gait, float step, long since) {}

    private static final class State {
        final SeaGround ground = new SeaGround();
        final List<Falling> falling = new ArrayList<>();
        float moved = -1;
        long ticked = -1;
    }

    // Those to draw this pass, by number: where from the sea's own place, their light, pose and turn, and as which pictures.
    private float[] x = new float[1024], y = x.clone(), z = x.clone(), turn = x.clone(), step = x.clone(), away = x.clone();
    private int[] light = new int[1024], gait = light.clone(), level = light.clone(), set = light.clone();

    @Override
    public ResourceLocation getTextureLocation(HordeSea sea) {
        return InfectedRenderer.Textures.of(SHAMBLER).skin();
    }

    @Override
    public boolean shouldRender(HordeSea sea, Frustum view, double cx, double cy, double cz) {
        shadows = view != null && view.getClass() != Frustum.class;
        if (shadows) shaded = sea.level().getGameTime();
        return sea.ready();
    }

    private Look look(HordeSea sea, int i) {
        return sea.runner(i) ? runner : looks.computeIfAbsent(sea.look(i), k -> new Look(k == null ? InfectedRenderer.Textures.of(SHAMBLER) : InfectedRenderer.Textures.of(SHAMBLER, k)));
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

    /** Where the {@code i}th is now, in {@link #one}, and how high; NaN where it is not to be seen. */
    private float stand(HordeSea sea, State s, int i, float partial, double sx, double sz) {
        sea.where(i, partial, s.moved, one);
        // Out there nobody is in the way, and all can have come there.
        if (one.x * one.x + one.z * one.z > 72 * 72) return s.ground.height(sx + one.x, sz + one.z);
        for (AbstractClientPlayer p : ((ClientLevel) sea.level()).players()) {
            if (!p.isSpectator()) one.makeWay(Mth.lerp(partial, p.xOld, p.getX()) - sx, Mth.lerp(partial, p.zOld, p.getZ()) - sz);
        }
        return s.ground.walked(sx + one.x, sz + one.z);
    }

    private void fall(HordeSea sea, State s, int i) {
        if (!s.ground.ready() || s.falling.size() > 400) return;
        float h = stand(sea, s, i, 0, sea.getX(), sea.getZ());
        if (!Float.isNaN(h)) s.falling.add(new Falling((float) (sea.getX() + one.x), h, (float) (sea.getZ() + one.z), look(sea, i), one.gait.ordinal(), one.step, sea.level().getGameTime()));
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
        runner.count = 0;
        int n = 0, whole = 0, all = sea.count();
        for (int i = 0; i < all; i++) {
            if (!sea.has(i)) continue;
            float h = stand(sea, s, i, partial, sx, sz);
            if (Float.isNaN(h)) continue;
            float up = (float) (h - sy), dx = one.x - ex, dy = up + 1 - ey, dz = one.z - ez, flat = Mth.sqrt(dx * dx + dz * dz), far = Mth.sqrt(flat * flat + dy * dy);
            if (shadows && far > SHADOWS) continue;
            if (!shadows && dx * ahead.x + dy * ahead.y + dz * ahead.z < far * narrow - 2) continue;
            if (n == x.length) grow();
            x[n] = one.x;
            y[n] = up;
            z[n] = one.z;
            turn[n] = (180 - one.yaw) * Mth.DEG_TO_RAD;
            step[n] = one.step;
            away[n] = far;
            gait[n] = one.gait.ordinal();
            light[n] = s.ground.light(sx + one.x, sz + one.z);
            if (!shadows && far < WHOLE && whole < MOST_WHOLE) {
                whole++;
                level[n] = -1;
            } else {
                float tall = pixels / far, down = flat < 0.1F ? 1.5F : (float) Math.atan(-dy / flat);
                int few = far < KNOTS[0] ? 0 : far < KNOTS[1] ? 1 : far < KNOTS[2] ? 2 : 3, above = few > 0 || down < LOOKS_DOWN[0] ? 0 : down < LOOKS_DOWN[1] ? 1 : 2;
                level[n] = few == 0 ? tall > 44 ? 0 : tall > 20 ? 1 : 2 : tall > 22 ? 0 : tall > 10 ? 1 : 2;
                set[n] = gait[n] << 8 | few << 4 | above;
            }
            look(sea, i).add(n++);
        }
        PoseStack.Pose at = pose.last();
        matrix.set(at.pose());
        lit = sea.level().getGameTime() - shaded < 20;
        draw(runner, at, buffers, ex, ez);
        for (Look l : looks.values()) draw(l, at, buffers, ex, ez);
        for (Falling f : s.falling) fallen(f, sea.level().getGameTime() - f.since + partial, sx, sy, sz, ex, ez, buffers);
    }

    private void grow() {
        int to = x.length * 2;
        x = Arrays.copyOf(x, to);
        y = Arrays.copyOf(y, to);
        z = Arrays.copyOf(z, to);
        turn = Arrays.copyOf(turn, to);
        step = Arrays.copyOf(step, to);
        away = Arrays.copyOf(away, to);
        light = Arrays.copyOf(light, to);
        gait = Arrays.copyOf(gait, to);
        level = Arrays.copyOf(level, to);
        set = Arrays.copyOf(set, to);
    }

    private void draw(Look l, PoseStack.Pose at, MultiBufferSource buffers, float ex, float ez) {
        if (l.count == 0) return;
        whole(l, at, buffers);
        // Which pictures there are to draw, a set at a time: each is a texture of its own.
        long[] order = new long[l.count];
        int m = 0;
        for (int k = 0; k < l.count; k++) if (level[l.at[k]] >= 0) order[m++] = (long) (set[l.at[k]] << 2 | level[l.at[k]]) << 32 | l.at[k];
        Arrays.sort(order, 0, m);
        for (int from = 0; from < m; ) {
            int key = (int) (order[from] >> 32), until = from;
            while (until < m && (int) (order[until] >> 32) == key) until++;
            SeaSprites pictures = l.of(key >> 10, key >> 6 & 15, key >> 2 & 15);
            if (pictures.ready()) {
                pictures(pictures, order, from, until, ex, ez, buffers.getBuffer(pictures.skin[key & 3]), false);
                if (!shadows) pictures(pictures, order, from, until, ex, ez, buffers.getBuffer(pictures.glow[key & 3]), true);
            }
            from = until;
        }
    }

    private void whole(Look l, PoseStack.Pose at, MultiBufferSource buffers) {
        boolean any = false;
        for (int k = 0; k < l.count && !any; k++) any = level[l.at[k]] < 0;
        if (!any) return;
        whole(l, at, buffers.getBuffer(RenderType.entityCutoutNoCull(l.textures.skin())), body, false);
        whole(l, at, buffers.getBuffer(RenderType.entityCutoutNoCull(l.textures.outer())), outer, false);
        whole(l, at, buffers.getBuffer(RenderType.eyes(l.textures.glow())), body, true);
        if (!lit && Minecraft.getInstance().options.entityShadows().get()) spots(l, buffers.getBuffer(SPOT));
    }

    /** The game's own dark spot under a mob near by, which a shader pack does away with. */
    private void spots(Look l, VertexConsumer out) {
        for (int k = 0; k < l.count; k++) {
            int i = l.at[k];
            if (level[i] >= 0) continue;
            float dark = 0.5F * (1 - away[i] * away[i] / 256) * LightTexture.sky(light[i]) / 15;
            if (dark <= 0.01F) continue;
            int shade = FastColor.ARGB32.color(Math.round(dark * 255), -1);
            for (int c = 0; c < 4; c++) {
                int u = c == 1 || c == 2 ? 1 : 0, v = c >= 2 ? 1 : 0;
                matrix.transformPosition(x[i] + u - 0.5F, y[i] + 0.02F, z[i] + v - 0.5F, corner);
                out.addVertex(corner.x, corner.y, corner.z, shade, u, v, OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0, 1, 0);
            }
        }
    }

    private void whole(Look l, PoseStack.Pose at, VertexConsumer out, CrowdMesh[][] of, boolean glow) {
        for (int k = 0; k < l.count; k++) {
            int i = l.at[k];
            if (level[i] < 0) of[gait[i]][Math.min(STEPS - 1, (int) (step[i] * STEPS))].draw(x[i], y[i], z[i], turn[i], light[i], at, out, glow, scratch);
        }
    }

    /** Each has its face to the eye, in the picture from that side. */
    private void pictures(SeaSprites from, long[] order, int first, int until, float ex, float ez, VertexConsumer out, boolean glow) {
        for (int k = first; k < until; k++) {
            int i = (int) order[k];
            float dx = ex - x[i], dz = ez - z[i], d = Mth.invSqrt(dx * dx + dz * dz + 1e-6F);
            dx *= d;
            dz *= d;
            quad(from, out, x[i], y[i] + SeaSprites.MIDDLE, z[i], dx, dz, -dx * from.sin, from.cos, -dz * from.sin, side(dx, dz, turn[i]), from.frame(step[i]), light[i], glow);
        }
    }

    private static int side(float dx, float dz, float turn) {
        return Math.floorMod(Math.round(((float) Mth.atan2(dx, dz) - turn) * SeaSprites.SIDES / Mth.TWO_PI), SeaSprites.SIDES);
    }

    /** One picture about x, y, z; dx, dz is the way to the eye, and ux, uy, uz the way its head is. */
    private void quad(SeaSprites sprites, VertexConsumer out, float x, float y, float z, float dx, float dz, float ux, float uy, float uz, int side, int frame, int light, boolean glow) {
        float w = sprites.wide / 2, h = SeaSprites.HIGH / 2, rx = dz * w, rz = -dx * w;
        float u0 = sprites.u(side, false), u1 = sprites.u(side, true), v0 = sprites.v(frame, true), v1 = sprites.v(frame, false);
        // The sides of one that are to be seen face the eye: a shader pack's sun falls on them as they do. The game's own light is in the pictures.
        float nx = lit ? dx * 0.8F : 0, ny = lit ? 0.6F : 1, nz = lit ? dz * 0.8F : 0;
        corner(out, x - rx - ux * h, y - uy * h, z - rz - uz * h, u0, v1, light, glow, nx, ny, nz);
        corner(out, x + rx - ux * h, y - uy * h, z + rz - uz * h, u1, v1, light, glow, nx, ny, nz);
        corner(out, x + rx + ux * h, y + uy * h, z + rz + uz * h, u1, v0, light, glow, nx, ny, nz);
        corner(out, x - rx + ux * h, y + uy * h, z - rz + uz * h, u0, v0, light, glow, nx, ny, nz);
    }

    private static final RenderType SPOT = RenderType.entityShadow(ResourceLocation.withDefaultNamespace("textures/misc/shadow.png"));
    private static final int SHINE = CoreGlowLayer.grey(CoreGlowLayer.WHOLE);

    private void corner(VertexConsumer out, float x, float y, float z, float u, float v, int light, boolean glow, float nx, float ny, float nz) {
        matrix.transformPosition(x, y, z, corner);
        out.addVertex(corner.x, corner.y, corner.z, glow ? SHINE : -1, u, v, OverlayTexture.NO_OVERLAY, glow ? LightTexture.FULL_BRIGHT : light, nx, ny, nz);
    }

    /** Over backwards, and then into the ground. */
    private void fallen(Falling f, float age, double sx, double sy, double sz, float ex, float ez, MultiBufferSource buffers) {
        SeaSprites pictures = f.look.of(f.gait, 0, 0);
        if (!pictures.ready()) return;
        float x = (float) (f.x - sx), y = (float) (f.y - sy), z = (float) (f.z - sz), dx = ex - x, dz = ez - z, d = Mth.invSqrt(dx * dx + dz * dz + 1e-6F);
        dx *= d;
        dz *= d;
        float over = Math.min(1, age / FALL), angle = over * over * Mth.HALF_PI * 0.95F, ux = -dx * Mth.sin(angle), uy = Mth.cos(angle), uz = -dz * Mth.sin(angle);
        y -= Math.max(0, age - FALL) / (GONE - FALL) * 0.5F;
        quad(pictures, buffers.getBuffer(pictures.skin[0]), x + ux * SeaSprites.MIDDLE, y + uy * SeaSprites.MIDDLE + 0.06F, z + uz * SeaSprites.MIDDLE, dx, dz, ux, uy, uz, 0, pictures.frame(f.step),
                LightTexture.pack(0, 15), false);
    }
}
