package dev.apoc.gear.client.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.fx.client.view.BrightWorld;
import dev.apoc.gear.ordnance.GlowStickBlock;
import dev.apoc.gear.ordnance.GlowStickBlockEntity;
import dev.apoc.gear.ordnance.Ordnance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.effect.MobEffects;
import org.joml.Matrix4f;

/**
 * Renders the bright green-white IR beacon glow over placed {@code chemlight_ir} blocks exclusively while night vision
 * ({@link BrightWorld#strength()} or {@link MobEffects#NIGHT_VISION}) is active.
 */
public final class GlowStickIrRenderer implements BlockEntityRenderer<GlowStickBlockEntity> {
    public GlowStickIrRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(
            GlowStickBlockEntity be, float partialTicks, PoseStack poseStack,
            MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (!be.getBlockState().is(Ordnance.CHEMLIGHT_IR_BLOCK.get()) || !nightVision()) return;
        Direction facing = be.getBlockState().hasProperty(GlowStickBlock.FACING)
                ? be.getBlockState().getValue(GlowStickBlock.FACING)
                : Direction.NORTH;
        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.5F);
        renderGlow(poseStack, buffer, facing);
        poseStack.popPose();
    }

    /** Whether the viewer sees infrared now: night vision from apoc-fx's bright world or vanilla's effect. */
    public static boolean nightVision() {
        Minecraft mc = Minecraft.getInstance();
        return BrightWorld.strength() > 0.0F || (mc.player != null && mc.player.hasEffect(MobEffects.NIGHT_VISION));
    }

    /** The IR glow of a stick lying at the pose's origin (its centre, on the ground), turned to {@code facing}. */
    public static void renderGlow(PoseStack poseStack, MultiBufferSource buffer, Direction facing) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot() + 22.5F));
        VertexConsumer vc = buffer.getBuffer(RenderType.lightning());
        Matrix4f mat = poseStack.last().pose();
        // Crisp bright green-white IR tube core matching chemlight_ir model dimensions
        drawBox(vc, mat, -0.075F, 0.005F, -0.29F, 0.075F, 0.12F, 0.27F, 215, 255, 225, 240);
        // Soft blooming IR beacon halo visible through NVGs from afar
        drawBox(vc, mat, -0.14F, 0.002F, -0.35F, 0.14F, 0.18F, 0.33F, 95, 255, 145, 95);
        poseStack.popPose();
    }

    private static void drawBox(
            VertexConsumer vc, Matrix4f m,
            float x0, float y0, float z0, float x1, float y1, float z1,
            int r, int g, int b, int a) {
        // Up
        quad(vc, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
        // Down
        quad(vc, m, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, r, g, b, a);
        // North
        quad(vc, m, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, r, g, b, a);
        // South
        quad(vc, m, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, r, g, b, a);
        // West
        quad(vc, m, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, r, g, b, a);
        // East
        quad(vc, m, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, r, g, b, a);
    }

    private static void quad(
            VertexConsumer vc, Matrix4f m,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a) {
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, a);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a);
    }
}
