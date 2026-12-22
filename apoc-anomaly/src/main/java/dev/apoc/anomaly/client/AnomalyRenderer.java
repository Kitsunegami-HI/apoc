package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.anomaly.field.AnomalyEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

/** Leaves the drawing of an anomaly to its look. */
public class AnomalyRenderer extends EntityRenderer<AnomalyEntity> {
    public AnomalyRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public void render(AnomalyEntity one, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        AnomalyLooks.of(one).render(one, partialTick, pose, buffers, light);
        super.render(one, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public boolean shouldRender(AnomalyEntity one, Frustum frustum, double x, double y, double z) {
        return one.shouldRender(x, y, z) && frustum.isVisible(one.bounds().inflate(AnomalyLooks.of(one).reach(one)));
    }

    @Override
    public ResourceLocation getTextureLocation(AnomalyEntity one) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
