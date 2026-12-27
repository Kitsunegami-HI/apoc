package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.fx.client.view.Views;
import dev.apoc.gear.ordnance.SlamMineBlock;
import dev.apoc.gear.ordnance.SlamMineBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Renders the faint green/cyan IR side-attack beam strictly when viewed through NVG goggles or thermal optics. */
public final class SlamMineIrRenderer implements BlockEntityRenderer<SlamMineBlockEntity> {
    public SlamMineIrRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(
            SlamMineBlockEntity be, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (!be.isArmed() || (!Views.goggles() && !Views.thermal())) return;
        Direction facing = be.getBlockState().getValue(SlamMineBlock.FACING);
        float len = Math.max(0.2F, be.beamLength());
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal());
        float x0 = (float) (0.5 - forward.x * 0.28);
        float y0 = (float) (0.5 - forward.y * 0.28);
        float z0 = (float) (0.5 - forward.z * 0.28);
        float x1 = (float) (x0 + forward.x * len);
        float y1 = (float) (y0 + forward.y * len);
        float z1 = (float) (z0 + forward.z * len);

        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        Matrix4f mat = poseStack.last().pose();
        vc.addVertex(mat, x0, y0, z0).setColor(80, 255, 200, 190).setNormal(poseStack.last(), (float) forward.x, (float) forward.y, (float) forward.z);
        vc.addVertex(mat, x1, y1, z1).setColor(80, 255, 200, 140).setNormal(poseStack.last(), (float) forward.x, (float) forward.y, (float) forward.z);
    }

    @Override
    public AABB getRenderBoundingBox(SlamMineBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(SlamMineBlockEntity.BEAM_MAX_RANGE);
    }
}
