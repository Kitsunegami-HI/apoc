package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.gear.ordnance.TripwireTrapBlock;
import dev.apoc.gear.ordnance.TripwireTrapBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Renders the mounted 3D throwable cradled on an armed {@link TripwireTrapBlock}. */
public final class TripwireTrapRenderer implements BlockEntityRenderer<TripwireTrapBlockEntity> {
    private final ItemRenderer itemRenderer;

    public TripwireTrapRenderer(BlockEntityRendererProvider.Context ctx) {
        this.itemRenderer = ctx.getItemRenderer();
    }

    @Override
    public void render(
            TripwireTrapBlockEntity be, float partialTicks, PoseStack poseStack,
            MultiBufferSource buffer, int packedLight, int packedOverlay) {
        ItemStack payload = be.payload();
        if (payload.isEmpty()) return;

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.22F, 0.5F);
        Direction.Axis axis = be.getBlockState().hasProperty(TripwireTrapBlock.AXIS)
                ? be.getBlockState().getValue(TripwireTrapBlock.AXIS)
                : Direction.Axis.Z;
        if (axis == Direction.Axis.X) {
            poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
        }
        poseStack.scale(0.45F, 0.45F, 0.45F);
        this.itemRenderer.renderStatic(
                payload, ItemDisplayContext.FIXED, packedLight, OverlayTexture.NO_OVERLAY,
                poseStack, buffer, be.getLevel(), (int) be.getBlockPos().asLong());
        poseStack.popPose();
    }
}
