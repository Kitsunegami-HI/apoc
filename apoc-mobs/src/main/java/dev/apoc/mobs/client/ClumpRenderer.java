package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Clump;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Swing about the grip, not the middle of the ball. */
public final class ClumpRenderer extends EntityRenderer<Clump> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocMobs.id("clump"), "main");
    private static final ResourceLocation SKIN = ApocMobs.id("textures/entity/infected/clump.png");
    private static final ResourceLocation GLOW = ApocMobs.id("textures/entity/infected/clump_glow.png");
    private final ModelPart ball;

    public ClumpRenderer(EntityRendererProvider.Context context) {
        super(context);
        ball = context.bakeLayer(LAYER).getChild("ball");
        shadowRadius = 0.6F;
    }

    @Override
    public void render(Clump clump, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = clump.tickCount + partial, scale = clump.getScale();
        pose.pushPose();
        pose.translate(0, 1.5F * scale, 0);
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        if (clump.isPassenger()) pose.mulPose(Axis.ZP.rotation(0.1F * Mth.sin(age * 0.12F)));
        pose.mulPose(Axis.YP.rotation(age * 0.025F));
        pose.scale(-scale, -scale, scale);
        ball.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN)), light,
                OverlayTexture.pack(0, OverlayTexture.v(clump.hurtTime > 0)));
        ball.render(pose, buffers.getBuffer(RenderType.eyes(GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(clump, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Clump clump) {
        return SKIN;
    }
}
