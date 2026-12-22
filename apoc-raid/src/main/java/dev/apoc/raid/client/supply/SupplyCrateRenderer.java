package dev.apoc.raid.client.supply;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.supply.SupplyCrate;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * A supply crate. The survivors' swings under its parachute as it comes down; the parachute falls to one side as it
 * lands, and lies there. The ark's comes down on its rockets, shaking, its band in its kit's colour. The lid of either
 * stands open once somebody has been in it.
 */
public class SupplyCrateRenderer extends EntityRenderer<SupplyCrate> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocRaid.id("supply_crate"), "main");
    public static final ModelLayerLocation POD_LAYER = new ModelLayerLocation(ApocRaid.id("supply_pod"), "main");
    private static final ResourceLocation TEXTURE = ApocRaid.id("textures/entity/supply_crate.png");
    private static final ResourceLocation POD_TEXTURE = ApocRaid.id("textures/entity/supply_pod.png");
    /** How high over the ground its parachute's middle is, which it swings about, in blocks. */
    private static final float HANGS_FROM = 6.5f;

    private final ModelPart crate, lid, parachute, cloth;
    private final ModelPart pod, band, cap;

    public SupplyCrateRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.9f;
        ModelPart root = context.bakeLayer(LAYER);
        crate = root.getChild("crate");
        lid = root.getChild("lid");
        parachute = root.getChild("parachute");
        cloth = root.getChild("cloth");
        ModelPart ark = context.bakeLayer(POD_LAYER);
        pod = ark.getChild("pod");
        band = ark.getChild("band");
        cap = ark.getChild("lid");
    }

    @Override
    public ResourceLocation getTextureLocation(SupplyCrate crate) {
        return crate.kind() == SupplyCrate.Kind.ARK ? POD_TEXTURE : TEXTURE;
    }

    @Override
    public void render(SupplyCrate entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        boolean ark = entity.kind() == SupplyCrate.Kind.ARK;
        pose.pushPose();
        if (ark && entity.state() == SupplyCrate.State.FALLING) {
            float time = entity.tickCount + partialTick;
            pose.mulPose(Axis.ZP.rotationDegrees(1.2f * Mth.sin(time * 1.3f)));
            pose.mulPose(Axis.XP.rotationDegrees(1.2f * Mth.sin(time * 1.7f + 1)));
        } else if (entity.state() == SupplyCrate.State.FALLING) {
            float time = entity.tickCount + partialTick;
            pose.translate(0, HANGS_FROM, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(5 * Mth.sin(time * 0.07f)));
            pose.mulPose(Axis.XP.rotationDegrees(3.5f * Mth.sin(time * 0.053f + 1)));
            pose.translate(0, -HANGS_FROM, 0);
        }
        // From the entity's space to the model's: as LivingEntityRenderer does.
        pose.mulPose(Axis.YP.rotationDegrees(180 - entity.getYRot()));
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.5f, 0);

        float open = entity.opened(partialTick);
        if (ark) {
            cap.xRot = -1.75f * open;
            VertexConsumer steel = buffers.getBuffer(RenderType.entityCutoutNoCull(POD_TEXTURE));
            pod.render(pose, steel, light, OverlayTexture.NO_OVERLAY);
            cap.render(pose, steel, light, OverlayTexture.NO_OVERLAY);
            band.render(pose, steel, light, OverlayTexture.NO_OVERLAY, 0xFF000000 | entity.colour());
            pose.popPose();
            super.render(entity, yaw, partialTick, pose, buffers, light);
            return;
        }
        lid.xRot = -1.9f * open;
        float sunk = entity.settled(partialTick), fallen = sunk * sunk;
        parachute.visible = sunk < 1;
        parachute.zRot = 1.35f * fallen;
        // Neither goes flatter than this: their gores lie so close that, pressed further, they would flicker.
        parachute.yScale = 1 - 0.65f * fallen;
        parachute.zScale = 1 - 0.4f * fallen;
        cloth.visible = sunk > 0.7f;
        // It spreads out as the parachute comes down on it.
        cloth.yScale = Mth.clampedLerp(0.5f, 1, (sunk - 0.7f) / 0.3f);

        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (ModelPart part : new ModelPart[]{crate, lid, parachute, cloth}) part.render(pose, solid, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }
}
