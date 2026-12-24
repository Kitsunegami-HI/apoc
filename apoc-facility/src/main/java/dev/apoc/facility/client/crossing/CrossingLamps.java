package dev.apoc.facility.client.crossing;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.crossing.CrossingSignalBlock;
import dev.apoc.facility.crossing.CrossingSignalBlockEntity;
import dev.apoc.facility.crossing.Crossings;
import dev.apoc.facility.crossing.Ringing;
import dev.apoc.fx.client.ShaderPacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Quaternionf;

/** The lamps of a level crossing's signal while it rings, over the dark ones its model has: first one, then the other. */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class CrossingLamps implements BlockEntityRenderer<CrossingSignalBlockEntity> {
    private static final ResourceLocation TEXTURE = ApocFacility.id("textures/entity/level_crossing_lamp.png");
    /** Where they are in the picture's frame (tools/art, {@code level_crossing_signal}), from the corner of the cell with the lamps, in blocks: x of each, y, their glass. */
    private static final float[] X = {7 / 16f, 19 / 16f};
    private static final float Y = 7.4f / 16, GLASS = 6.42f / 16, RADIUS = 2.3f / 16, HAZE = 0.62f;
    private static final Vec3 BELL = new Vec3(13 / 16.0, 29.8 / 16, 5 / 16.0);

    private CrossingLamps() {}

    @SubscribeEvent
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Crossings.SIGNAL.get(), context -> new CrossingLamps());
    }

    /** Where its bell hangs. */
    static Vec3 bell(CrossingSignalBlockEntity signal) {
        return world(signal, BELL);
    }

    /** A point of the picture's frame, which faces north, in the world. */
    private static Vec3 world(CrossingSignalBlockEntity signal, Vec3 at) {
        Vec3 turned = at.subtract(0.5, 0, 0.5).yRot((float) Math.toRadians(-turn(signal)));
        return Vec3.atLowerCornerOf(signal.getBlockPos()).add(turned.x + 0.5, turned.y, turned.z + 0.5);
    }

    /** By how many degrees it is turned from north, clockwise as seen from above. */
    private static float turn(CrossingSignalBlockEntity signal) {
        return switch (signal.getBlockState().getValue(CrossingSignalBlock.FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    @Override
    public void render(CrossingSignalBlockEntity signal, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Ringing ringing = signal.ringing();
        Level level = signal.getLevel();
        if (ringing == null || level == null) return;
        int lit = ringing.lamp(level.getGameTime() + (double) partialTick - ringing.start());
        if (lit < 0) return;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-turn(signal)));
        pose.translate(-0.5, 0, -0.5);
        glass(pose.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), X[lit], GLASS, RADIUS, lit == 0 ? 0.25f : 0);
        // What one sees of its light in the air: less from the side, for its hood, and none from behind. A shader pack makes its own of what
        // shines, and may draw this one, which is to be added to what is behind it, as a black square.
        if (ShaderPacks.inUse()) {
            pose.popPose();
            return;
        }
        Direction front = signal.getBlockState().getValue(CrossingSignalBlock.FACING);
        Vec3 lamp = world(signal, new Vec3(X[lit], Y, GLASS)), eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(lamp).normalize();
        float seen = (float) (eye.x * front.getStepX() + eye.z * front.getStepZ());
        if (seen > 0.05f) haze(pose, buffers.getBuffer(RenderType.eyes(TEXTURE)), X[lit], Math.min(1, 1.5f * seen));
        pose.popPose();
    }

    /** The round of a lamp's glass; the corners of the picture are clear. */
    private static void glass(PoseStack.Pose pose, VertexConsumer out, float x, float z, float r, float u) {
        // Seen from the front its right is towards x 0.
        vertex(pose, out, x + r, Y - r, z, u, 0.5f, 1);
        vertex(pose, out, x - r, Y - r, z, u + 0.25f, 0.5f, 1);
        vertex(pose, out, x - r, Y + r, z, u + 0.25f, 0, 1);
        vertex(pose, out, x + r, Y + r, z, u, 0, 1);
    }

    /** Turned to the eye, and a little before the lamp. */
    private static void haze(PoseStack pose, VertexConsumer out, float x, float strong) {
        pose.pushPose();
        pose.translate(x, Y, GLASS - 0.06f);
        // Out of the block's frame, into the camera's.
        pose.mulPose(pose.last().pose().getUnnormalizedRotation(new Quaternionf()).invert());
        pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        PoseStack.Pose at = pose.last();
        vertex(at, out, -HAZE, -HAZE, 0, 0.5f, 1, strong);
        vertex(at, out, HAZE, -HAZE, 0, 1, 1, strong);
        vertex(at, out, HAZE, HAZE, 0, 1, 0, strong);
        vertex(at, out, -HAZE, HAZE, 0, 0.5f, 0, strong);
        pose.popPose();
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, float u, float v, float strong) {
        out.addVertex(pose, x, y, z).setColor(strong, strong, strong, 1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    @Override
    public AABB getRenderBoundingBox(CrossingSignalBlockEntity signal) {
        return new AABB(signal.getBlockPos()).inflate(1.5);
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}
