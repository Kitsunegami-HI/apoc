package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

/** Renders thrown tactical ordnance projectiles using their 3D world item models. */
public final class ThrownOrdnanceRenderer extends EntityRenderer<ThrownOrdnanceEntity> {
    private final ItemRenderer itemRenderer;

    public ThrownOrdnanceRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.itemRenderer = ctx.getItemRenderer();
    }

    @Override
    public void render(
            ThrownOrdnanceEntity entity, float entityYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.translate(0.0F, 0.14F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        if (!entity.isBurning() && entity.getDeltaMovement().lengthSqr() > 0.0025) {
            float spin = (entity.tickCount + partialTicks) * 28.0F;
            poseStack.mulPose(Axis.XP.rotationDegrees(spin));
        }
        poseStack.scale(1.15F, 1.15F, 1.15F);
        int light = entity.isBurning() ? 0x00F000F0 : packedLight;
        this.itemRenderer.renderStatic(
                entity.getItem(), ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY,
                poseStack, buffer, entity.level(), entity.getId());
        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownOrdnanceEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
