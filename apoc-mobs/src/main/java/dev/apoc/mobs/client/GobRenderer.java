package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.kind.Gob;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Draws a gob of acid: a lump, tumbling, and a smaller one after it. */
public class GobRenderer extends EntityRenderer<Gob> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocMobs.id("gob"), "main");
    private static final ResourceLocation TEXTURE = ApocMobs.id("textures/entity/gob.png");

    private final ModelPart gob;

    public GobRenderer(EntityRendererProvider.Context context) {
        super(context);
        gob = context.bakeLayer(LAYER);
        shadowRadius = 0.15F;
    }

    public static LayerDefinition create() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("gob", CubeListBuilder.create().texOffs(0, 0).addBox(-3, -3, -3, 6, 6, 6), PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 16);
    }

    @Override
    public void render(Gob entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float turned = (entity.tickCount + partialTick) * 23;
        pose.pushPose();
        pose.translate(0, 0.2F, 0);
        pose.mulPose(Axis.YP.rotationDegrees(turned));
        pose.mulPose(Axis.XP.rotationDegrees(turned * 1.3F));
        gob.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.translate(0.2F, 0.16F, 0.1F);
        pose.scale(0.5F, 0.5F, 0.5F);
        gob.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Gob entity) {
        return TEXTURE;
    }
}
