package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.gear.ordnance.GlowStickBlock;
import dev.apoc.gear.ordnance.ThrownGlowStickEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A thrown chemlight or road flare: in flight the item, glowing; lying where it could not become a block, the placed
 * stick's own model, full-bright in its colour. The IR stick is a plain stick to the naked eye and glows only under night
 * vision, as the block does ({@link GlowStickIrRenderer}).
 */
public final class ThrownGlowStickRenderer extends ThrownItemRenderer<ThrownGlowStickEntity> {
    private final BlockRenderDispatcher blocks;

    public ThrownGlowStickRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.blocks = ctx.getBlockRenderDispatcher();
    }

    @Override
    protected int getBlockLightLevel(ThrownGlowStickEntity entity, BlockPos pos) {
        return entity.isInfrared() ? super.getBlockLightLevel(entity, pos) : 15;
    }

    @Override
    public void render(
            ThrownGlowStickEntity entity, float entityYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        if (!entity.isResting()) {
            super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
            return;
        }
        BlockState state = entity.glowState();
        if (state == null) return;
        boolean infrared = entity.isInfrared();
        boolean nightVision = infrared && GlowStickIrRenderer.nightVision();
        poseStack.pushPose();
        poseStack.translate(-0.5F, 0.0F, -0.5F);
        blocks.renderSingleBlock(state, poseStack, buffer,
                infrared && !nightVision ? packedLight : LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
        if (nightVision) GlowStickIrRenderer.renderGlow(poseStack, buffer, state.getValue(GlowStickBlock.FACING));
    }
}
