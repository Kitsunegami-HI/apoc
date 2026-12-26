package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.entity.Infected;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;

/**
 * The growth over the body, carried by its limbs as they were just posed, gone with those it has lost. Before one goes off
 * its sacs swell and flicker, faster and faster.
 */
public class GrowthLayer extends RenderLayer<Infected, InfectedModel> {
    /** How bright it is at rest, of full. */
    static final float REST = 0.7F;
    /** How much the sacs have swollen when they go off. */
    private static final float SWOLLEN = 0.5F;

    private final Growth growth;

    GrowthLayer(RenderLayerParent<Infected, InfectedModel> parent, Growth growth) {
        super(parent);
        this.growth = growth;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Infected entity, float limbSwing, float limbSwingAmount, float partialTick,
                       float ageInTicks, float netHeadYaw, float headPitch) {
        if (entity.isInvisible()) return;
        getParentModel().carry(growth);
        float fuse = entity.act() > 0 && entity.archetype().goesOff() ? entity.actProgress(partialTick) : 0, throb = throb(fuse);
        growth.swell(1 + SWOLLEN * fuse * (0.7F + 0.3F * throb));
        growth.render(growth.root, pose, buffers, light, InfectedRenderer.overlay(entity, partialTick), fuse > 0 ? 0.6F + 0.4F * throb : REST);
    }

    /** 0–1 and back, over and over, the faster the nearer {@code fuse} is to 1. */
    static float throb(float fuse) {
        return fuse == 0 ? 0 : 0.5F - 0.5F * Mth.cos(fuse * fuse * 9 * Mth.TWO_PI);
    }
}
