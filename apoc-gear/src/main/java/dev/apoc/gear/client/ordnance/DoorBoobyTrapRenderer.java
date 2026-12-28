package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.gear.ordnance.DoorBoobyTrapBlock;
import dev.apoc.gear.ordnance.DoorBoobyTrapBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Renders the mounted grenade strapped into a {@link DoorBoobyTrapBlock} bracket. */
public final class DoorBoobyTrapRenderer implements BlockEntityRenderer<DoorBoobyTrapBlockEntity> {
    public DoorBoobyTrapRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(
            DoorBoobyTrapBlockEntity be, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight, int packedOverlay) {
        ItemStack payload = be.payload();
        if (payload.isEmpty()) return;
        Direction facing = be.getBlockState().getValue(DoorBoobyTrapBlock.FACING);
        poseStack.pushPose();
        poseStack.translate(
                0.5 - facing.getStepX() * 0.30,
                0.38,
                0.5 - facing.getStepZ() * 0.30);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        poseStack.scale(0.55F, 0.55F, 0.55F);
        Minecraft.getInstance().getItemRenderer().renderStatic(
                payload, ItemDisplayContext.FIXED, packedLight, packedOverlay,
                poseStack, buffers, be.getLevel(), (int) be.getBlockPos().asLong());
        poseStack.popPose();
    }
}
