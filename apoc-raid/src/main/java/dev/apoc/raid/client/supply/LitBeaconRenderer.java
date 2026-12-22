package dev.apoc.raid.client.supply;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.fx.client.beam.LightBeam;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.extraction.LitBeacon;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * An extraction beacon burning: its mast comes up, its rings rise off it and turn, faster and faster, and the light over it
 * grows from a thread to a column as its time comes.
 */
public class LitBeaconRenderer extends EntityRenderer<LitBeacon> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocRaid.id("extraction_beacon"), "main");
    private static final ResourceLocation TEXTURE = ApocRaid.id("textures/entity/extraction_beacon.png"), GLOW = ApocRaid.id("textures/entity/extraction_beacon_glow.png");
    private static final int LIGHT = 0x68E9D8;
    private static final float HEIGHT = 14;

    private final ModelPart body, mast, ring, halo;

    public LitBeaconRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.35f;
        ModelPart root = context.bakeLayer(LAYER);
        body = root.getChild("body");
        mast = root.getChild("mast");
        ring = root.getChild("ring");
        halo = root.getChild("halo");
    }

    @Override
    public ResourceLocation getTextureLocation(LitBeacon beacon) {
        return TEXTURE;
    }

    @Override
    public void render(LitBeacon beacon, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float through = beacon.through(partialTick), time = beacon.tickCount + partialTick;
        float up = Mth.clamp(time / 14, 0, 1);
        up = up * up * (3 - 2 * up);
        mast.y = mast.getInitialPose().y - 5 * up;
        ring.y = ring.getInitialPose().y - up * (6 + 5 * through + Mth.sin(time * 0.11f));
        halo.y = halo.getInitialPose().y - up * (9 + 11 * through + Mth.sin(time * 0.13f + 2));
        // How far it has turned: its speed grows evenly from one end to the other, so this grows with the square.
        float turned = time * 0.06f + 14 * through * through;
        ring.yRot = turned;
        halo.yRot = -1.6f * turned;
        ring.xRot = 0.16f * up * Mth.sin(time * 0.05f);
        halo.zRot = 0.2f * up * Mth.sin(time * 0.06f + 1);

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - beacon.getYRot()));
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.5f, 0);
        for (ModelPart part : new ModelPart[] {body, mast, ring, halo}) {
            part.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
            part.render(pose, buffers.getBuffer(RenderType.eyes(GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        super.render(beacon, yaw, partialTick, pose, buffers, light);
    }

    /** The light in the air over each there is. */
    static void beams(float partialTick, Consumer<LightBeam> beams) {
        LitBeacon.SEEN.removeIf(beacon -> beacon.isRemoved() || beacon.level() != Minecraft.getInstance().level);
        for (LitBeacon beacon : LitBeacon.SEEN) {
            float through = beacon.through(partialTick);
            Vec3 at = beacon.position().add(0, 0.4, 0);
            float beat = 0.85f + 0.15f * Mth.sin((beacon.tickCount + partialTick) * (0.15f + 0.35f * through));
            beams.accept(new LightBeam(at, at.add(0, HEIGHT, 0), 0.12f + 0.5f * through, 0.3f + 0.9f * through, LIGHT, (0.35f + 0.65f * through) * beat));
        }
    }
}
