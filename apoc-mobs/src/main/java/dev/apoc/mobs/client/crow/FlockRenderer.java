package dev.apoc.mobs.client.crow;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.crow.CrowFlock;
import dev.apoc.mobs.crow.Ring;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws the birds of every flock in one go, right after the entities: with depth, before anything see-through, so that
 * apoc-fx's haze lies over them as over the land behind. Not as the marker's entity: vanilla (and Sodium) draw no entity whose
 * own bit of the world is out of sight, and the marker lies behind the trees.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
public final class FlockRenderer {
    /** Nearer than this a bird is drawn as a crow in full. */
    private static final double FULL = 22;
    /** So much larger than life the far ones are drawn. */
    private static final float LARGER = 1.5F;
    private static final Ring.Bird BIRD = new Ring.Bird();
    private static @Nullable CrowModel<CrowFlock> model;
    /** What drawing them took, for the scenes that measure it: nanoseconds and birds, summed up. */
    public static long nanos, birds, frames;

    private FlockRenderer() {}

    @SubscribeEvent
    static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        long from = System.nanoTime(), drawn = birds;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderType.entityCutoutNoCull(CrowModel.TEXTURE);
        CrowFlock.eachSeen(flock -> {
            if (flock.level() == level) draw(flock, level, event.getCamera().getPosition(), event.getFrustum(), partial, event.getPoseStack(), buffers.getBuffer(type));
        });
        if (birds == drawn) return;
        buffers.endBatch(type);
        nanos += System.nanoTime() - from;
        frames++;
    }

    private static void draw(CrowFlock flock, ClientLevel level, Vec3 eye, Frustum frustum, float partial, PoseStack pose, VertexConsumer out) {
        if (!frustum.isVisible(flock.air())) return;
        CrowFlock.Settings s = flock.settings();
        Ring ring = flock.ring();
        double time = level.getGameTime() + (double) partial;
        float fright = flock.fright(partial), rain = level.getRainLevel(partial);
        for (int n = 0; n < s.count(); n++) {
            float gone = Ring.gone(ring.seed(), n, level.getDayTime(), rain, s.always());
            if (gone >= 1) continue;
            ring.place(n, time, fright, gone, BIRD);
            double x = flock.getX() + BIRD.x - eye.x, y = flock.getY() + BIRD.y - eye.y, z = flock.getZ() + BIRD.z - eye.z;
            birds++;
            pose.pushPose();
            pose.translate(x, y, z);
            pose.mulPose(Axis.YP.rotationDegrees(-BIRD.yaw));
            pose.mulPose(Axis.XP.rotationDegrees(-BIRD.climb));
            int light = LightTexture.pack(0, 15);
            double off = Math.sqrt(x * x + y * y + z * z);
            if (off > FULL) {
                // Further off a little larger than life, or it would be a speck and no bird.
                float size = 1 + (LARGER - 1) * (float) Mth.clamp((off - FULL) / FULL, 0, 1);
                pose.scale(size, size, size);
                CrowFar.draw(out, pose.last(), BIRD.wing, BIRD.glide, BIRD.bank, light);
            } else {
                full(pose, out, light);
            }
            pose.popPose();
        }
    }

    /** One that somebody has climbed up to. */
    private static void full(PoseStack pose, VertexConsumer out, int light) {
        if (model == null) model = new CrowModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(CrowModel.LAYER));
        pose.mulPose(Axis.ZP.rotation(BIRD.bank));
        // As a mob is drawn: upside down, its feet at the origin, the bill to -z.
        pose.scale(-1, -1, 1);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate(0, -1.501F + 0.25F, 0);
        model.pose(CrowActs.flying(BIRD.wing, 0, 0).withWings(BIRD.wing, 0, 0.93F * BIRD.glide).withTail(0.12F + 0.2F * BIRD.glide));
        model.renderToBuffer(pose, out, light, OverlayTexture.NO_OVERLAY);
    }

    /** The marker itself is never seen. */
    public static final class Nothing extends EntityRenderer<CrowFlock> {
        public Nothing(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public boolean shouldRender(CrowFlock flock, Frustum frustum, double x, double y, double z) {
            return false;
        }

        @Override
        public ResourceLocation getTextureLocation(CrowFlock flock) {
            return CrowModel.TEXTURE;
        }
    }
}
