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
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Sample the infected's own poses once at resource load. Draw a whole texture at a time, including in a shadow pass. */
public final class CrowdRenderer extends EntityRenderer<HordeCrowd> {
    private static final ResourceLocation SHAMBLER = ApocMobs.id("shambler");
    private static final InfectedRenderer.Textures PLAIN = InfectedRenderer.Textures.of(SHAMBLER);
    private static final int STEPS = 64;
    private final CrowdMesh[] skin, outer;
    private final Map<ResourceLocation, InfectedRenderer.Textures> looks = new HashMap<>();
    private final Map<Walkers, AABB[]> boxes = new WeakHashMap<>();
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private final Walkers.Walker walker = new Walkers.Walker();
    private final CrowdMesh.Scratch scratch = new CrowdMesh.Scratch();
    private Visible[] visible = new Visible[0];
    private Frustum frustum;

    public CrowdRenderer(EntityRendererProvider.Context context) {
        super(context);
        skin = bake(new InfectedModel(context.bakeLayer(InfectedModel.LAYER)));
        outer = bake(new InfectedModel(context.bakeLayer(InfectedModel.OUTER)));
        looks.put(null, PLAIN);
    }

    /** The walk's poses, then those of standing still. */
    private static CrowdMesh[] bake(InfectedModel model) {
        CrowdMesh[] frames = Arrays.copyOf(CrowdMesh.bake(model, InfectedAnimations.SHAMBLE, InfectedAnimations.IDLE, STEPS), STEPS * 2);
        System.arraycopy(CrowdMesh.bake(model, InfectedAnimations.IDLE, null, STEPS), 0, frames, STEPS, STEPS);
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

    private void draw(Visible v, PoseStack.Pose pose, VertexConsumer out, CrowdMesh[] frames, boolean glow) {
        frames[v.frame].draw(v.x, v.y, v.z, v.turn, v.light, pose, out, glow, scratch);
    }

    private static final class Visible {
        float x, y, z, turn;
        int frame, light;
        boolean near;
        InfectedRenderer.Textures look;
    }
}
