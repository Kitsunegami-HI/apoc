package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Leaver;
import dev.apoc.mobs.horde.Tide;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws a {@link HordeSea}: the nearest few of them with the infected's own body, all others as pictures of it
 * ({@link SeaSprites}), wherever the land of this client reaches, from right behind the real ones to the horizon. All
 * through the game's own entity drawing, so a shader pack lights them as it does every mob.
 */
public final class SeaRenderer extends EntityRenderer<HordeSea> {
    private static final ResourceLocation SHAMBLER = ApocMobs.id("shambler");
    private static final int STEPS = 16;
    /** Nearer than this they are drawn whole, but no more than so many. */
    private static final double WHOLE = 26;
    private static final int MOST_WHOLE = 24;
    /** Of those on their way more: some of them were real, and right before one. Nearer than {@link #FACE_TO_FACE} each is whole. */
    private static final int MOST_LEAVERS_WHOLE = 60;
    private static final double FACE_TO_FACE = 9;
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
    private final Map<Kind, Look> looks = new HashMap<>();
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
    }

    private static CrowdMesh[][] gaits(InfectedModel model) {
        CrowdMesh[][] all = new CrowdMesh[Tide.Gait.values().length][];
        all[Tide.Gait.STAND.ordinal()] = CrowdMesh.bake(model, InfectedAnimations.IDLE, null, STEPS);
        all[Tide.Gait.WALK.ordinal()] = CrowdMesh.bake(model, InfectedAnimations.SHAMBLE, InfectedAnimations.IDLE, STEPS);
        all[Tide.Gait.RUN.ordinal()] = CrowdMesh.bake(model, InfectedAnimations.RUN, null, STEPS);
        return all;
    }

    private record Kind(ResourceLocation type, @Nullable ResourceLocation strain) {}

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

    private final class State implements HordeSea.Watcher {
        final HordeSea sea;
        final SeaGround ground = new SeaGround();
        final List<Falling> falling = new ArrayList<>();
        final Map<Integer, Walking> walking = new LinkedHashMap<>();
        float moved = -1;
        long ticked = -1;

        State(HordeSea sea) {
            this.sea = sea;
        }

        @Override
        public void falls(int id) {
            Walking w = walking.remove(id);
            if (!ground.ready() || falling.size() > 400) return;
            long now = sea.level().getGameTime();
            if (w != null) {
                falling.add(new Falling((float) w.leaver.x, w.y, (float) w.leaver.z, w.look, Tide.Gait.WALK.ordinal(), w.leaver.step, now));
                return;
            }
            float h = id < 0 ? Float.NaN : stand(sea, this, id, 0, sea.getX(), sea.getZ());
            if (!Float.isNaN(h)) falling.add(new Falling((float) (sea.getX() + one.x), h, (float) (sea.getZ() + one.z), look(sea, id), one.gait.ordinal(), one.step, now));
        }

        /** It goes from where it is seen to stand, and as it stands. */
        @Override
        public void turns(int id) {
            if (!ground.ready()) return;
            float h = stand(sea, this, id, 0, sea.getX(), sea.getZ());
            if (Float.isNaN(h)) return;
            walking.put(id, new Walking(new Leaver(id, sea.kind(id), sea.runner(id) ? null : sea.look(id), sea.getX() + one.x, sea.getZ() + one.z, one.yaw, one.step, sea.getX(), sea.getZ()),
                    look(sea, id), h));
        }

        @Override
        public void walks(int id, ResourceLocation kind, @Nullable ResourceLocation strain, Vec3 at, float yaw, @Nullable Entity entity) {
            if (entity instanceof LivingEntity living) {
                at = entity.position();
                yaw = living.yBodyRot;
            }
            walking.put(id, new Walking(new Leaver(id, kind, strain, at.x, at.z, yaw, 0, sea.getX(), sea.getZ()), look(new Kind(kind, strain)), (float) at.y));
        }

        @Override
        public void stays(int id) {
            walking.remove(id);
        }

        /** One tick of all those on their way. */
        void walk() {
            List<AbstractClientPlayer> players = ((ClientLevel) sea.level()).players();
            walking.values().removeIf(w -> {
                w.yOld = w.y;
                w.leaver.go(ground.footing(), 0.05F);
                for (AbstractClientPlayer p : players) if (!p.isSpectator() && Math.abs(p.getY() - w.y) < 2) w.leaver.makeWay(p.getX(), p.getZ());
                float h = ground.walked(w.leaver.x, w.leaver.z);
                // Where it is not known what it walks on it walks on as it did; but off the land that is known it is gone.
                if (Float.isNaN(h) && !ground.known(w.leaver.x, w.leaver.z)) return true;
                if (Float.isNaN(w.y)) w.yOld = w.y = h;
                else if (!Float.isNaN(h)) w.y += Mth.clamp(h - w.y, -0.5F, 0.35F);
                return w.leaver.gone();
            });
        }
    }

    /** One on its way, as it is drawn: how high it is besides. */
    private static final class Walking {
        final Leaver leaver;
        final Look look;
        float y, yOld;
        /** Of how many its picture is ({@link #KNOTS}): as many as where it turned, or one that goes far would be more and more; then fewer. -1 until it is drawn. */
        int few = -1;

        Walking(Leaver leaver, Look look, float y) {
            this.leaver = leaver;
            this.look = look;
            this.y = yOld = y;
        }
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
        return look(new Kind(sea.kind(i), sea.runner(i) ? null : sea.look(i)));
    }

    private Look look(Kind kind) {
        return looks.computeIfAbsent(kind, k -> new Look(k.strain == null ? InfectedRenderer.Textures.of(k.type) : InfectedRenderer.Textures.of(k.type, k.strain)));
    }

    /** Once a tick, at the first drawing in it. */
    private State state(HordeSea sea) {
        State s = states.computeIfAbsent(sea, State::new);
        long now = sea.level().getGameTime();
        if (s.ticked == now) return s;
        // With the window out of sight, or a slow picture, some are made up for.
        int ticks = s.ticked < 0 ? 0 : (int) Math.min(20, now - s.ticked);
        s.ticked = now;
        s.ground.tick((ClientLevel) sea.level(), sea.getX(), sea.getZ());
        // They walk up into the gaps; they are not put there.
        s.moved = s.moved < 0 ? sea.lost() : s.moved + Mth.clamp(sea.lost() - s.moved, -2, 2 + (sea.lost() - s.moved) * 0.03F);
        s.falling.removeIf(f -> now - f.since > GONE);
        if (s.ground.ready()) for (int i = 0; i < ticks; i++) s.walk();
        sea.watch(s);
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
        seen = new Seen(s, ex, ey, ez, sx, sz, ahead, narrow, pixels);
        drawn = whole = 0;
        // Those on their way first: some are nearer than any other.
        for (Walking w : s.walking.values()) {
            if (Float.isNaN(w.y)) continue;
            Leaver l = w.leaver;
            float under = l.sunk(), px = (float) (Mth.lerp(partial, l.xOld, l.x) - sx), pz = (float) (Mth.lerp(partial, l.zOld, l.z) - sz);
            // Near the horizon a few become fewer, where one more or less is not to be seen.
            if (w.few > 0) {
                float far = Mth.sqrt((px - ex) * (px - ex) + (pz - ez) * (pz - ez)) + (l.id * 7 & 15);
                w.few = Math.min(w.few, far > 170 ? 0 : far > 150 ? 1 : far > 130 ? 2 : 3);
            }
            int few = put(w.look, px, (float) (Mth.lerp(partial, w.yOld, w.y) - sy) - under * under * 2.2F, pz,
                    Mth.rotLerp(partial, l.yawOld, l.yaw), l.step, l.speed > 0.35F ? Tide.Gait.WALK : Tide.Gait.STAND, MOST_LEAVERS_WHOLE, w.few);
            if (w.few < 0) w.few = few;
        }
        whole = 0;
        int all = sea.count();
        for (int i = sea.first(); i < all; i = sea.next(i)) {
            float h = stand(sea, s, i, partial, sx, sz);
            if (!Float.isNaN(h)) put(look(sea, i), one.x, (float) (h - sy), one.z, one.yaw, one.step, one.gait, MOST_WHOLE, -1);
        }
        PoseStack.Pose at = pose.last();
        matrix.set(at.pose());
        lit = sea.level().getGameTime() - shaded < 20;
        for (Look l : looks.values()) draw(l, at, buffers, ex, ez);
        for (Falling f : s.falling) fallen(f, sea.level().getGameTime() - f.since + partial, sx, sy, sz, ex, ez, buffers);
    }

    /** From where they are seen this pass, and how far to each side. */
    private record Seen(State state, float ex, float ey, float ez, double sx, double sz, Vector3f ahead, float narrow, float pixels) {}

    private Seen seen;
    private int drawn, whole;

    /** One more to draw, if it is to be seen: whole, or as which picture, and of how many: {@code few}, or below 0 by how far it is. Returns which. */
    private int put(Look look, float px, float py, float pz, float yaw, float phase, Tide.Gait how, int mostWhole, int few) {
        float dx = px - seen.ex, dy = py + 1 - seen.ey, dz = pz - seen.ez, flat = Mth.sqrt(dx * dx + dz * dz), far = Mth.sqrt(flat * flat + dy * dy);
        if (few < 0) few = far < KNOTS[0] ? 0 : far < KNOTS[1] ? 1 : far < KNOTS[2] ? 2 : 3;
        if (shadows && far > SHADOWS) return few;
        if (!shadows && dx * seen.ahead.x + dy * seen.ahead.y + dz * seen.ahead.z < far * seen.narrow - 2) return few;
        if (drawn == x.length) grow();
        int n = drawn++;
        x[n] = px;
        y[n] = py;
        z[n] = pz;
        turn[n] = (180 - yaw) * Mth.DEG_TO_RAD;
        step[n] = phase;
        away[n] = far;
        gait[n] = how.ordinal();
        light[n] = seen.state.ground.light(seen.sx + px, seen.sz + pz);
        if (!shadows && (far < FACE_TO_FACE || far < WHOLE && whole < mostWhole)) {
            whole++;
            level[n] = -1;
        } else {
            float tall = seen.pixels / far, down = flat < 0.1F ? 1.5F : (float) Math.atan(-dy / flat);
            int above = few > 0 || down < LOOKS_DOWN[0] ? 0 : down < LOOKS_DOWN[1] ? 1 : 2;
            level[n] = few == 0 ? tall > 44 ? 0 : tall > 20 ? 1 : 2 : tall > 22 ? 0 : tall > 10 ? 1 : 2;
            set[n] = gait[n] << 8 | few << 4 | above;
        }
        look.add(n);
        return few;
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
