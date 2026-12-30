package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.horde.HordeCrowd;
import dev.apoc.mobs.horde.Walkers;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Sample the infected's own poses once at resource load. Draw a whole texture at a time, including in a shadow pass. */
public final class CrowdRenderer extends EntityRenderer<HordeCrowd> {
    private static final ResourceLocation SHAMBLER = ApocMobs.id("shambler");
    private static final InfectedRenderer.Textures PLAIN = InfectedRenderer.Textures.of(SHAMBLER);
    private static final int STEPS = 64;
    private static final int GLOW = CoreGlowLayer.grey(CoreGlowLayer.WHOLE);
    private final Mesh[] skin, outer;
    private final Map<ResourceLocation, InfectedRenderer.Textures> looks = new HashMap<>();
    private final Map<Walkers, AABB[]> boxes = new WeakHashMap<>();
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private final Walkers.Walker walker = new Walkers.Walker();
    private final Matrix4f transform = new Matrix4f();
    private final Matrix3f normal = new Matrix3f();
    private final Vector3f vertex = new Vector3f(), direction = new Vector3f();
    private Visible[] visible = new Visible[0];
    private Frustum frustum;

    public CrowdRenderer(EntityRendererProvider.Context context) {
        super(context);
        skin = bake(new InfectedModel(context.bakeLayer(InfectedModel.LAYER)));
        outer = bake(new InfectedModel(context.bakeLayer(InfectedModel.OUTER)));
        looks.put(null, PLAIN);
    }

    private static Mesh[] bake(InfectedModel model) {
        Mesh[] frames = new Mesh[STEPS * 2];
        PoseStack pose = new PoseStack();
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501, 0);
        model.showCrystals(false);
        Vector3f scratch = new Vector3f();
        for (int i = 0; i < frames.length; i++) {
            model.root().getAllParts().forEach(part -> part.resetPose());
            long time = (long) i * 4000 / STEPS;
            KeyframeAnimations.animate(model, InfectedAnimations.IDLE, time, 1, scratch);
            if (i < STEPS) KeyframeAnimations.animate(model, InfectedAnimations.SHAMBLE, time, 1, scratch);
            frames[i] = new Mesh();
            model.renderToBuffer(pose, frames[i], 0, OverlayTexture.NO_OVERLAY, -1);
        }
        return frames;
    }

    @Override
    public ResourceLocation getTextureLocation(HordeCrowd crowd) {
        return PLAIN.skin();
    }

    @Override
    public boolean shouldRender(HordeCrowd crowd, Frustum view, double x, double y, double z) {
        frustum = view;
        return crowd.count() > 0;
    }

    /** One conservative box per lane per segment. Frustum takes immutable boxes. */
    private static AABB[] boxes(Walkers way) {
        AABB[] result = new AABB[way.size() * 15];
        for (int i = 0; i < way.size() - 1; i++) {
            Walkers.Point a = way.point(i), b = way.point(i + 1);
            double dx = b.x() - a.x(), dz = b.z() - a.z(), length = Math.max(0.001, Math.hypot(dx, dz));
            for (int lane = -7; lane <= 7; lane++) {
                double x = -lane * dz / length, z = lane * dx / length;
                result[i * 15 + lane + 7] = new AABB(a.x() + x, a.floor(lane), a.z() + z, b.x() + x, b.floor(lane), b.z() + z)
                        .inflate(2 + Math.abs(lane), 1, 2 + Math.abs(lane)).expandTowards(0, 2, 0);
            }
        }
        return result;
    }

    @Override
    public void render(HordeCrowd crowd, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (crowd.count() == 0 || crowd.way() == null) return;
        if (visible.length < crowd.count()) {
            int from = visible.length;
            visible = Arrays.copyOf(visible, crowd.count());
            for (int i = from; i < visible.length; i++) visible[i] = new Visible();
        }
        Vec3 eye = entityRenderDispatcher.camera.getPosition();
        double x = Mth.lerp(partial, crowd.xOld, crowd.getX()), y = Mth.lerp(partial, crowd.yOld, crowd.getY()), z = Mth.lerp(partial, crowd.zOld, crowd.getZ());
        AABB[] bounds = boxes.computeIfAbsent(crowd.way(), CrowdRenderer::boxes);
        float time = (crowd.level().getGameTime() % 800 + partial) / 80;
        int count = 0;
        boolean near = false;
        for (int i = crowd.first(); i < crowd.count(); i++) {
            if (!crowd.walker(i, partial, walker)) continue;
            double d = eye.distanceToSqr(walker.x, walker.y, walker.z);
            if (d > 128 * 128 || frustum != null && !frustum.isVisible(bounds[walker.segment * 15 + 7 + (int) Math.round(walker.offset)])) continue;
            Visible v = visible[count++];
            v.x = (float) (walker.x - x);
            v.y = (float) (walker.y - y);
            v.z = (float) (walker.z - z);
            v.turn = (180 - walker.yaw) * Mth.DEG_TO_RAD;
            v.frame = (int) ((time * walker.rate + walker.phase) * STEPS) % STEPS + (walker.walking ? 0 : STEPS);
            v.light = LevelRenderer.getLightColor(crowd.level(), at.set(walker.x, walker.y + 1, walker.z));
            v.look = looks.computeIfAbsent(crowd.look(walker.look), id -> InfectedRenderer.Textures.of(SHAMBLER, id));
            v.near = d <= 48 * 48;
            near |= v.near;
        }
        if (count == 0) return;
        for (InfectedRenderer.Textures look : looks.values()) {
            VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(look.skin()));
            for (int i = 0; i < count; i++) if (visible[i].look == look) draw(visible[i], pose.last(), out, skin, false);
        }
        if (near) {
            VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(PLAIN.outer()));
            for (int i = 0; i < count; i++) if (visible[i].near) draw(visible[i], pose.last(), out, outer, false);
        }
        for (InfectedRenderer.Textures look : looks.values()) {
            VertexConsumer out = buffers.getBuffer(RenderType.eyes(look.glow()));
            for (int i = 0; i < count; i++) if (visible[i].look == look) draw(visible[i], pose.last(), out, skin, true);
        }
    }

    private void draw(Visible v, PoseStack.Pose pose, VertexConsumer out, Mesh[] frames, boolean glow) {
        transform.set(pose.pose()).translate(v.x, v.y, v.z).rotateY(v.turn);
        normal.set(pose.normal()).rotateY(v.turn);
        Mesh mesh = frames[v.frame];
        float[] data = mesh.data;
        for (int i = 0; i < mesh.size; i += 8) {
            transform.transformPosition(data[i], data[i + 1], data[i + 2], vertex);
            if ((i & 31) == 0) normal.transform(data[i + 5], data[i + 6], data[i + 7], direction);
            out.addVertex(vertex.x, vertex.y, vertex.z, glow ? GLOW : -1, data[i + 3], data[i + 4], OverlayTexture.NO_OVERLAY,
                    glow ? LightTexture.FULL_BRIGHT : v.light, direction.x, direction.y, direction.z);
        }
    }

    private static final class Visible {
        float x, y, z, turn;
        int frame, light;
        boolean near;
        InfectedRenderer.Textures look;
    }

    /** ModelPart emits complete vertices. Keep their positions, texture coordinates and normals. */
    private static final class Mesh implements VertexConsumer {
        private float[] data = new float[8 * 24 * 7];
        private int size;

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if (size == data.length) data = Arrays.copyOf(data, size * 2);
            data[size++] = x;
            data[size++] = y;
            data[size++] = z;
            data[size++] = u;
            data[size++] = v;
            data[size++] = nx;
            data[size++] = ny;
            data[size++] = nz;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            addVertex(x, y, z, -1, 0, 0, 0, 0, 0, 0, 0);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            data[size - 5] = u;
            data[size - 4] = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            data[size - 3] = x;
            data[size - 2] = y;
            data[size - 1] = z;
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
    }
}
