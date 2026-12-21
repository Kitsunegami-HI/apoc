package dev.apoc.meme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.Tub;
import dev.apoc.meme.TubBlock;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.AABB;

/** The single surface starts inside the head rim and extends into the foot. */
final class WaterSurface implements BlockEntityRenderer<Tub> {
    private static final RenderType WATER = RenderType.entityTranslucent(ApocMeme.id("textures/block/surface.png"));

    @Override
    public AABB getRenderBoundingBox(Tub tub) {
        var foot = tub.getBlockState().getValue(TubBlock.FACING).getOpposite();
        return new AABB(tub.getBlockPos()).expandTowards(foot.getStepX(), 0, foot.getStepZ());
    }

    @Override
    public void render(Tub tub, float partial, PoseStack stack, MultiBufferSource source, int light, int overlay) {
        if (tub.amount() == 0) return;
        stack.pushPose();
        stack.translate(.5, tub.surface(), .5);
        stack.mulPose(Axis.YP.rotationDegrees(180 - tub.getBlockState().getValue(TubBlock.FACING).toYRot()));
        VertexConsumer out = source.getBuffer(WATER);
        int argb = 0xC8000000 | tub.color();
        PoseStack.Pose pose = stack.last();
        for (int i = 0; i < 4; i++) {
            int u = i >= 2 ? 1 : 0;
            int v = i == 1 || i == 2 ? 1 : 0;
            out.addVertex(pose, (u - .5f) * .76f, 0, -.38f + v * 1.76f)
                    .setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose, 0, 1, 0);
        }
        stack.popPose();
    }
}
