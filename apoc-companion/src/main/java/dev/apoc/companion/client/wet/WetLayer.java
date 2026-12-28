package dev.apoc.companion.client.wet;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.client.wet.WetProfile.Mark;
import dev.apoc.companion.client.wet.WetProfile.Surface;
import dev.apoc.companion.client.wet.Wetness.Material;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** One additional batch of small translucent details, collected only on surfaces the body renderer actually drew. */
public final class WetLayer {
    private static final ResourceLocation WATER = ApocCompanion.id("textures/entity/wet/beads.png");
    private static final int MAX = 2048;
    /** Scratch space owned by a renderer, reused after each entity has flushed its details. */
    public static final class Batch {
        private final float[] points = new float[MAX * 16];
        private final int[] colours = new int[MAX];
    }

    private final WetWorld world;
    private final Wetness state;
    private final WetProfile profile;
    private final float time, detail;
    private final int tick;
    private final Matrix4f toFeet;
    private final float[] points;
    private final int[] colours;
    private final Vector3f origin = new Vector3f(), u = new Vector3f(), v = new Vector3f(), pos = new Vector3f();
    private int count;

    public WetLayer(Batch batch, WetWorld world, WetProfile profile, Matrix4f entity, int tick, float time, double distance) {
        this.world = world;
        this.state = world.state;
        this.profile = profile;
        this.tick = tick;
        this.time = time;
        detail = (float) Math.clamp((24 - distance) / 8, 0, 1);
        toFeet = new Matrix4f(entity).invert();
        points = batch.points;
        colours = batch.colours;
    }

    /** The caller restores the pose before visiting children. Never scale down an entire chain. */
    public void shape(PoseStack stack, GeoBone b) {
        if (detail > 0) {
            boolean retriever = profile.response == WetProfile.Response.RETRIEVER;
            boolean floppy = retriever || profile.response == WetProfile.Response.LOP;
            int i = switch (b.getName()) {
                case "RightSideHair" -> floppy ? -1 : 0;
                case "LeftSideHair" -> floppy ? -1 : 1;
                case "RightVelvet" -> 0;
                case "LeftVelvet" -> 1;
                case "Tail5" -> profile.response == WetProfile.Response.LOP ? 3 : -1;
                case "RightHand" -> 2;
                case "Tail10" -> 3;
                case "Pony6" -> retriever ? ShoreAction.PONY : -1;
                case "LeftHand" -> 4;
                default -> -1;
            };
            if (i >= 0) {
                Vector3f tip = new Vector3f(b.getPivotX(), b.getPivotY(), b.getPivotZ());
                if (i == 2 || i == 4) tip.y -= 2;
                // Offsets from the last moving joint to the end of each tuft, in model units.
                if (retriever) {
                    if (i < 2) tip.add(i == 0 ? .4F : -.4F, -3.14F, -.45F);
                    if (i == 3) tip.add(1.46F, 1.6F, .01F);
                    if (i == ShoreAction.PONY) tip.add(.19F, -.57F, 1.01F);
                } else if (floppy && i < 2) {
                    tip.add(i == 0 ? 1.09F : -1.70F, i == 0 ? -4.93F : -4.76F, -.20F);
                } else if (i < 2) tip.y -= 8;
                tip.div(16);
                stack.last().pose().transformPosition(tip);
                world.tip(i, tick, toFeet.transformPosition(tip), retriever);
            }
        }
        var section = profile.sections.get(b);
        if (section == null) return;
        float width = 1 - (1 - profile.taper) * state.at(Material.FUR, section.band());
        if (width >= 1) return;
        float x = b.getPivotX() / 16, y = b.getPivotY() / 16, z = b.getPivotZ() / 16;
        stack.translate(x, y, z);
        stack.mulPose(section.rotation());
        stack.scale(width, 1, width);
        stack.mulPose(section.inverse());
        stack.translate(-x, -y, -z);
    }

    public Surface surface(GeoCube cube) {
        return profile.surfaces.get(cube);
    }

    public WetMask.Tile[] tiles(GeoQuad quad) {
        return profile.tiles.get(quad);
    }

    public int colour(Surface s, float y) {
        float band = Math.clamp((y * 16 - 2.5F) / 5, 0, Wetness.BANDS - 1);
        int i = (int) band;
        float a = state.at(s.material(), i), b = state.at(s.material(), Math.min(i + 1, Wetness.BANDS - 1));
        float t = Math.min(1, s.variation() * (a + (band - i) * (b - a)));
        int rgb = s.tint();
        return 0xff000000 | (255 - Math.round(t * (255 - (rgb >> 16)))) << 16
                | (255 - Math.round(t * (255 - ((rgb >> 8) & 255)))) << 8 | (255 - Math.round(t * (255 - (rgb & 255))));
    }

    public void collect(Surface s, GeoQuad quad, Matrix4f matrix, Vector3f normal) {
        if (detail <= 0 || count >= MAX) return;
        Mark highlight = profile.highlights.get(quad);
        if (highlight != null) emit(s, quad, matrix, normal, highlight);
        Mark mark = profile.marks.get(quad);
        if (mark != null && count < MAX) emit(s, quad, matrix, normal, mark);
    }

    private void emit(Surface s, GeoQuad quad, Matrix4f matrix, Vector3f normal, Mark mark) {
        // Keep one moving droplet per original face, even across a painted seam.
        WetMask.Tile[] tiles = profile.tiles.get(quad);
        if (tiles != null) {
            float x = mark.u() + mark.width() / 2, y = mark.v() + mark.height() / 2;
            if (mark.flip()) y = 1 - y;
            float a = mark.swap() ? y : x, b = mark.swap() ? x : y;
            for (var tile : tiles) {
                if (a >= tile.x() && b >= tile.y() && a < tile.x() + tile.w() && b < tile.y() + tile.h()) {
                    s = tile.surface();
                    break;
                }
            }
        }
        float wet = state.at(s.material(), s.band());
        if (wet <= 0) return;
        boolean drop = mark.sprite() == 0;
        float film = state.beads(s.band());
        if (drop && film <= 0) return;
        var vertices = quad.vertices();
        matrix.transformPosition(vertices[0].position(), origin);
        matrix.transformPosition(vertices[mark.swap() ? 3 : 1].position(), u).sub(origin);
        matrix.transformPosition(vertices[mark.swap() ? 1 : 3].position(), v).sub(origin);
        if (mark.flip()) {
            origin.add(v);
            v.negate();
        }
        // Ignore the far side of solid cuboids. The renderer turns a two-sided sheet's normal to the camera.
        float dot = normal.dot(origin);
        if (dot >= 0) return;
        float facing = -dot / Math.max(.01F, origin.length());
        float phase = time * (.22F + mark.seed() * .19F) + mark.seed() * 7;
        phase -= (float) Math.floor(phase);
        float y = mark.v(), h = mark.height();
        float alpha;
        if (drop) {
            boolean running = mark.seed() > .71F;
            if (running) y = phase * (1 - h);
            alpha = film * (running ? Math.min(1, 8 * Math.min(phase, 1 - phase)) : .93F);
        } else {
            float shine = Math.max(0, 1 - 2.4F * Math.abs(facing - .79F));
            alpha = (.36F + .55F * shine) * wet * (.65F + .35F * film);
        }
        int opacity = Math.round(detail * Math.clamp(alpha, 0, 1) * 255);
        if (opacity <= 3) return;
        // Offset in the direction of the camera-facing side, including mirrored geometry.
        origin.fma(.0015F, normal).fma(mark.u(), u).fma(y, v);
        u.mul(mark.width());
        v.mul(h);
        colours[count] = opacity << 24 | (drop || s.material() == Material.SKIN ? 0xffffff : profile.shine);
        int k = count++ * 16;
        store(k, origin);
        store(k + 3, u);
        store(k + 6, v);
        store(k + 9, normal);
        points[k + 12] = mark.sprite();
    }

    private void store(int k, Vector3f a) {
        points[k] = a.x;
        points[k + 1] = a.y;
        points[k + 2] = a.z;
    }

    public void flush(MultiBufferSource buffers, int light, int overlay) {
        if (count == 0) return;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(WATER));
        for (int i = 0; i < count; i++) {
            int k = i * 16;
            for (int corner = 0; corner < 4; corner++) {
                int a = corner == 1 || corner == 2 ? 1 : 0, b = corner >= 2 ? 1 : 0;
                pos.set(points[k], points[k + 1], points[k + 2]);
                if (a != 0) pos.add(points[k + 3], points[k + 4], points[k + 5]);
                if (b != 0) pos.add(points[k + 6], points[k + 7], points[k + 8]);
                out.addVertex(pos.x, pos.y, pos.z, colours[i], (points[k + 12] + .015F + a * .97F) / 4, .015F + b * .97F,
                        overlay, light, points[k + 9], points[k + 10], points[k + 11]);
            }
        }
    }
}
