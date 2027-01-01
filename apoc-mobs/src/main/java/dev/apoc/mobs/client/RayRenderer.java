package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Ray;
import dev.apoc.mobs.entity.RayPart;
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

/** The same wave travels along the three spans here and on the hit boxes. */
public final class RayRenderer extends EntityRenderer<Ray> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocMobs.id("ray"), "main");
    private static final ResourceLocation SKIN = ApocMobs.id("textures/entity/infected/ray.png");
    private static final ResourceLocation GLOW = ApocMobs.id("textures/entity/infected/ray_glow.png");
    private final ModelPart body;

    public RayRenderer(EntityRendererProvider.Context context) {
        super(context);
        body = context.bakeLayer(LAYER).getChild("body");
        shadowRadius = 0.9F;
    }

    @Override
    public void render(Ray ray, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float phase = ray.phase(partial);
        body.xRot = Mth.lerp(partial, ray.xRotO, ray.getXRot()) * Mth.DEG_TO_RAD;
        body.zRot = ray.bank();
        side(ray, phase, "left", RayPart.LEFT);
        side(ray, phase, "right", RayPart.RIGHT);
        ModelPart tail = body;
        for (int i = 1; i <= 4; i++) {
            tail = tail.getChild("tail_" + i);
            tail.yRot = 0.24F * body.zRot + 0.09F * Mth.sin(phase * 0.5F - i * 0.7F);
            tail.xRot = -0.05F + 0.06F * Mth.sin(phase - i * 0.6F);
        }
        pose.pushPose();
        pose.translate(0, 1.5, 0);
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(-1, -1, 1);
        body.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN)), light, OverlayTexture.pack(0, OverlayTexture.v(ray.hurtTime > 0)));
        float glow = 1 - (1 - CoreGlowLayer.WHOLE) * ray.coreLeft();
        body.render(pose, buffers.getBuffer(RenderType.eyes(GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, CoreGlowLayer.grey(glow));
        pose.popPose();
        super.render(ray, yaw, partial, pose, buffers, light);
    }

    private void side(Ray ray, float phase, String name, int side) {
        ModelPart wing = body.getChild("wing_" + name);
        wing.visible = !ray.lost(side);
        wing.zRot = side * Ray.fold(phase, 0);
        ModelPart middle = wing.getChild("wing_" + name + "_2");
        middle.zRot = side * Ray.fold(phase, 1);
        middle.getChild("wing_" + name + "_3").zRot = side * Ray.fold(phase, 2);
        body.getChild("fin_" + name).yRot = side * (0.12F + 0.08F * Mth.sin(phase));
        ModelPart arm = body.getChild("arm_" + name);
        boolean down = ray.reaching() || ray.isVehicle();
        arm.xRot = down ? -body.xRot : 1.1F + 0.1F * Mth.sin(phase);
        arm.zRot = down ? -body.zRot : -side * 0.25F;
        arm.yScale = down ? 1.5F : 1;
        arm.getChild("hand_" + name).xRot = ray.isVehicle() ? 0 : ray.reaching() ? -0.2F : 0.5F;
    }

    @Override
    public ResourceLocation getTextureLocation(Ray ray) {
        return SKIN;
    }
}
