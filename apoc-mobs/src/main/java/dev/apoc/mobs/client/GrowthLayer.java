package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The growth over the body, carried by its limbs as they were just posed, gone with those it has lost. It brightens as the
 * body winds up to something, and what is full swells; the sacs of one about to go off flicker, faster and faster.
 */
public class GrowthLayer extends RenderLayer<Infected, InfectedModel> {
    /** How bright it is at rest, of full. */
    static final float REST = 0.7F;
    /** How much the sacs have swollen when they go off. */
    private static final float SWOLLEN = 0.5F;

    private final Growth.All growths;
    private final ResourceLocation type;

    GrowthLayer(RenderLayerParent<Infected, InfectedModel> parent, Growth.All growths, ResourceLocation type) {
        super(parent);
        this.growths = growths;
        this.type = type;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Infected entity, float limbSwing, float limbSwingAmount, float partialTick,
                       float ageInTicks, float netHeadYaw, float headPitch) {
        Growth growth = growths.of(type, entity.strainId());
        if (growth == null || entity.isInvisible()) return;
        getParentModel().carry(growth);
        if (growth.water != null && entity instanceof WaterInfected of) growth.water.move(of, ageInTicks, partialTick);
        // Winding up to something it brightens and swells, and keeps so while it is at it.
        float act = entity.act() > 0 ? entity.actProgress(partialTick) : entity.act() < 0 ? 1 : 0;
        float throb = entity.archetype().goesOff() ? throb(act) : act;
        growth.swell(1 + SWOLLEN * act * (0.7F + 0.3F * throb));
        growth.render(pose, buffers, light, InfectedRenderer.overlay(entity, partialTick), act > 0 ? 0.6F + 0.4F * throb : REST, act);
    }

    /** 0–1 and back, over and over, the faster the nearer {@code fuse} is to 1. */
    static float throb(float fuse) {
        return fuse == 0 ? 0 : 0.5F - 0.5F * Mth.cos(fuse * fuse * 9 * Mth.TWO_PI);
    }
}
