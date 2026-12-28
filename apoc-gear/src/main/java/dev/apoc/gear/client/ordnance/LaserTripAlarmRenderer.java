package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.fx.client.view.Views;
import dev.apoc.gear.ordnance.LaserTripAlarmBlock;
import dev.apoc.gear.ordnance.LaserTripAlarmBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Renders the subtle red tripwire laser beam when nearby (<=2.5m), through NVG/thermal, or while triggered. */
public final class LaserTripAlarmRenderer implements BlockEntityRenderer<LaserTripAlarmBlockEntity> {
    public LaserTripAlarmRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(
            LaserTripAlarmBlockEntity be, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight, int packedOverlay) {
        boolean triggered = be.getBlockState().getValue(LaserTripAlarmBlock.TRIGGERED);
        LocalPlayer player = Minecraft.getInstance().player;
        boolean close = player != null && be.getBlockPos().distToCenterSqr(player.position()) <= 2.5 * 2.5;
        boolean optic = Views.goggles() || Views.thermal();
        if (!triggered && !close && !optic) return;

        Direction facing = be.getBlockState().getValue(LaserTripAlarmBlock.FACING);
        float len = Math.max(0.2F, be.beamLength());
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal());
        float x0 = (float) (0.5 - forward.x * 0.30);
        float y0 = (float) (0.5 - forward.y * 0.30);
        float z0 = (float) (0.5 - forward.z * 0.30);
        float x1 = (float) (x0 + forward.x * len);
        float y1 = (float) (y0 + forward.y * len);
        float z1 = (float) (z0 + forward.z * len);

        int alpha = triggered ? 240 : (optic ? 210 : 120);
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        Matrix4f mat = poseStack.last().pose();
        vc.addVertex(mat, x0, y0, z0).setColor(255, triggered ? 60 : 30, 30, alpha).setNormal(poseStack.last(), (float) forward.x, (float) forward.y, (float) forward.z);
        vc.addVertex(mat, x1, y1, z1).setColor(255, triggered ? 60 : 30, 30, alpha / 2).setNormal(poseStack.last(), (float) forward.x, (float) forward.y, (float) forward.z);
    }

    @Override
    public AABB getRenderBoundingBox(LaserTripAlarmBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(LaserTripAlarmBlockEntity.BEAM_MAX_RANGE);
    }
}
