package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.entity.Anchor;
import dev.apoc.mobs.entity.Hauler;
import dev.apoc.mobs.entity.InfectedTypes;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws a hauler's anchor out of his hand, and the chain to it: the parts of what grows on him, the links that lie across his chest one after another. */
public class AnchorRenderer extends EntityRenderer<Anchor> {
    /** How long a link is as it is drawn, and how far from the end of the anchor's own chain its arms are, in blocks. */
    private static final float LINK = 3.7238F / 16, ANCHOR = 21.5F / 16;
    private static final ResourceLocation TEXTURE = Growth.texture("hauler_growth");

    private final ModelPart anchor, flat, edge;

    public AnchorRenderer(EntityRendererProvider.Context context) {
        super(context);
        Growth on = new Growth.All(context::bakeLayer).of(InfectedTypes.HAULER.getId(), null);
        anchor = on.named("anchor");
        flat = on.named("p1");
        edge = on.named("p2");
        for (ModelPart part : new ModelPart[] {anchor, flat, edge}) part.loadPose(PartPose.ZERO);
    }

    @Override
    public void render(Anchor entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Hauler hauler = entity.hauler();
        if (hauler == null) return;
        Vec3 own = entity.getPosition(partialTick);
        Entity hooked = entity.hooked();
        Vec3 at = hooked == null ? own : entity.where(hooked.getPosition(partialTick), hooked.getViewYRot(partialTick));
        Vec3 hand = hauler.hand().subtract(hauler.position()).add(hauler.getPosition(partialTick)), way = at.subtract(hand);
        float length = (float) way.length();
        if (length < 0.01F) return;
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        pose.pushPose();
        pose.translate(hand.x - own.x, hand.y - own.y, hand.z - own.z);
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), way.toVector3f().normalize()));
        float chain = Math.max(0, length - ANCHOR);
        int links = (int) Math.ceil(chain / LINK);
        // From the anchor back to the hand: what is too much of the last one is in the hand.
        for (int i = 1; i <= links; i++) {
            pose.pushPose();
            pose.translate(0, chain - i * LINK, 0);
            (i % 2 == 0 ? flat : edge).render(pose, buffer, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        pose.translate(0, length - ANCHOR, 0);
        anchor.render(pose, buffer, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    /** The chain may be in sight where neither end is. */
    @Override
    public boolean shouldRender(Anchor entity, Frustum frustum, double x, double y, double z) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(Anchor entity) {
        return TEXTURE;
    }
}
