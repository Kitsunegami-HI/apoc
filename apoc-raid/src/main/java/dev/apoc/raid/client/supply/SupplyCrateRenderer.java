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
 * A supply crate: swinging under its parachute as it comes down; the parachute falls to one side as it lands, and lies
 * there; the lid stands open once somebody has been in it.
 */
public class SupplyCrateRenderer extends EntityRenderer<SupplyCrate> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocRaid.id("supply_crate"), "main");
    private static final ResourceLocation TEXTURE = ApocRaid.id("textures/entity/supply_crate.png");
    /** How high over the ground its parachute's middle is, which it swings about, in blocks. */
    private static final float HANGS_FROM = 6.5f;

    private final ModelPart crate, lid, parachute, cloth;

    public SupplyCrateRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.9f;
        ModelPart root = context.bakeLayer(LAYER);
        crate = root.getChild("crate");
        lid = root.getChild("lid");
        parachute = root.getChild("parachute");
        cloth = root.getChild("cloth");
    }

    @Override
    public ResourceLocation getTextureLocation(SupplyCrate crate) {
        return TEXTURE;
    }

    @Override
    public void render(SupplyCrate entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        if (entity.state() == SupplyCrate.State.FALLING) {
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
        lid.xRot = -1.9f * open;
        float sunk = entity.settled(partialTick), fallen = sunk * sunk;
        parachute.visible = sunk < 1;
        parachute.zRot = 1.35f * fallen;
        parachute.yScale = 1 - 0.85f * fallen;
        parachute.zScale = 1 - 0.4f * fallen;
        cloth.visible = sunk > 0.7f;
        // It spreads out as the parachute comes down on it.
        cloth.yScale = Mth.clamp((sunk - 0.7f) / 0.3f, 0.05f, 1);

        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (ModelPart part : new ModelPart[]{crate, lid, parachute, cloth}) part.render(pose, solid, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }
}
