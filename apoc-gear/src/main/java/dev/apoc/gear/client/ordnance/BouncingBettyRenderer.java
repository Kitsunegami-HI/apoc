package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.gear.ordnance.BouncingBettyBlockEntity;
import dev.apoc.gear.ordnance.Ordnance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Renders the leaping cast-iron bounding charge rising from 0 to +1.30m during the OZM-72 launch window. */
public final class BouncingBettyRenderer implements BlockEntityRenderer<BouncingBettyBlockEntity> {
    public BouncingBettyRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(
            BouncingBettyBlockEntity be, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (!be.isLeaping()) return;
        float progress = be.leapProgress(partialTick);
        float height = 1.30F * progress;
        poseStack.pushPose();
        poseStack.translate(0.5, 0.16 + height, 0.5);
        poseStack.scale(0.65F, 0.65F, 0.65F);
        Minecraft.getInstance().getItemRenderer().renderStatic(
                new ItemStack(Ordnance.BOUNCING_BETTY.get()),
                ItemDisplayContext.FIXED,
                packedLight, packedOverlay, poseStack, buffers, be.getLevel(), (int) be.getBlockPos().asLong());
        poseStack.popPose();
    }
}
