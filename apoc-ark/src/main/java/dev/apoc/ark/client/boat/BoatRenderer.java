package dev.apoc.ark.client.boat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.CabinBoat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/** The boat as it is for now: its boxes ({@link BoatShape}), plain grey. */
final class BoatRenderer extends EntityRenderer<CabinBoat> {
    private static final ResourceLocation PLAIN = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    BoatRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(CabinBoat boat, float yaw, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees((float) -(boat.drawn(partialTick).yaw() % 360)));
        PoseStack.Pose pose = stack.last();
        VertexConsumer to = buffers.getBuffer(RenderType.entitySolid(PLAIN));
        BoatShape.draw((box, colour) -> box(pose, to, box, 0xFF000000 | colour, light));
        stack.popPose();
    }

    private static void box(PoseStack.Pose p, VertexConsumer v, AABB b, int colour, int light) {
        float x0 = (float) b.minX, y0 = (float) b.minY, z0 = (float) b.minZ, x1 = (float) b.maxX, y1 = (float) b.maxY, z1 = (float) b.maxZ;
        face(p, v, colour, light, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x1 - x0, z1 - z0);
        face(p, v, colour, light, 0, -1, 0, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, x1 - x0, z1 - z0);
        face(p, v, colour, light, 0, 0, -1, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1 - x0, y1 - y0);
        face(p, v, colour, light, 0, 0, 1, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x1 - x0, y1 - y0);
        face(p, v, colour, light, -1, 0, 0, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, z1 - z0, y1 - y0);
        face(p, v, colour, light, 1, 0, 0, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, z1 - z0, y1 - y0);
    }

    /** Four corners, then how wide and high it is, for the texture to keep its size. */
    private static void face(PoseStack.Pose p, VertexConsumer v, int colour, int light, float nx, float ny, float nz, float... at) {
        float w = at[12], h = at[13];
        float[][] uv = {{0, 0}, {0, h}, {w, h}, {w, 0}};
        for (int i = 0; i < 4; i++) {
            v.addVertex(p, at[i * 3], at[i * 3 + 1], at[i * 3 + 2]).setColor(colour).setUv(uv[i][0], uv[i][1]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(CabinBoat boat) {
        return PLAIN;
    }
}
