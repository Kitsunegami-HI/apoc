package dev.apoc.raid.client.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.nest.NestCore;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * A nest's core ({@link CoreShape}): it swells and its veins flare with its heart, twice each beat, faster the more its
 * nest is roused; its eye follows whoever is nearest, and blinks. Dead, it swells white and is gone. Far off a coarser
 * shape stands for it.
 */
public class NestCoreRenderer extends EntityRenderer<NestCore> {
    private static final ResourceLocation TEXTURE = ApocRaid.id("textures/entity/nest_core.png");
    /** Further than this it is the coarser one (blocks). */
    private static final double FAR = 24;

    private record Model(CoreShape shape, CoreMesh[] body, float eyeMiddle, CoreMesh[] eye) {
        static Model make() {
            CoreShape shape = CoreShape.flesh(), eye = CoreShape.eyeball(shape.eyeRadius);
            return new Model(shape, new CoreMesh[] {CoreMesh.of(shape, 1), CoreMesh.of(shape.half(), 2)}, eye.n / 2f,
                    new CoreMesh[] {CoreMesh.of(eye, 1), CoreMesh.of(eye.half(), 2)});
        }
    }

    private static Model model;

    public NestCoreRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    private static Model model() {
        if (model == null) model = Model.make();
        return model;
    }

    /** How far a heart is swollen at {@code beats}: two strokes a beat, the second the weaker; 0–1. */
    static float swollen(float beats) {
        float t = beats - Mth.floor(beats);
        return Math.min(1, stroke(t) + stroke(t - 1) + 0.6f * stroke(t - 0.2f));
    }

    private static float stroke(float t) {
        return (float) Math.exp(-t * t / (0.06 * 0.06));
    }

    @Override
    public void render(NestCore core, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(core, yaw, partialTick, pose, buffers, light);
        Model m = model();
        int lod = entityRenderDispatcher.distanceToSqr(core) > FAR * FAR ? 1 : 0;
        float beat = swollen(core.beats(partialTick)), dying = core.deathTime > 0 ? Math.min(1, (core.deathTime + partialTick) / NestCore.BURST_TICKS) : 0;
        float swell = 1 + 0.03f * beat + 0.4f * dying * dying, scale = swell * core.size() / CoreShape.ACROSS / 16;
        float glow = Math.max(dying, 0.7f + 0.15f * core.alert() / 100f + 0.15f * beat);
        int overlay = LivingEntityRenderer.getOverlayCoords(core, dying * dying);
        VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(TEXTURE));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-core.getYRot()));
        pose.scale(scale, scale, scale);
        pose.translate(-m.shape.n / 2f, 0, -m.shape.n / 2f);
        m.body[lod].draw(pose.last(), out, light, overlay, glow);
        pose.translate(m.shape.eyeX, m.shape.eyeY, m.shape.eyeZ);
        pose.mulPose(Axis.YP.rotationDegrees(-core.eyeYaw(partialTick)));
        pose.mulPose(Axis.XP.rotationDegrees(core.eyePitch(partialTick)));
        pose.scale(1, 1 - 0.85f * core.blink(partialTick), 1);
        pose.translate(-m.eyeMiddle, -m.eyeMiddle, -m.eyeMiddle);
        m.eye[lod].draw(pose.last(), out, light, overlay, 1);
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(NestCore core) {
        return TEXTURE;
    }
}
