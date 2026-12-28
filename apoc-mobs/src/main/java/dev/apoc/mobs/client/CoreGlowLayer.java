package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.entity.Infected;
import java.util.function.Function;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;

/**
 * The core and its cracks, drawn full-bright over the body (design doc, mobs: no health bar; the core's pattern brightens
 * as it takes damage). Dim on a whole core, bright on one nearly gone; when it shatters it flashes white and holds while
 * the body crumbles. Of one asleep on the bed of the sea it is bright, whole or not: that is how one sees them from a boat, at night.
 */
public class CoreGlowLayer extends RenderLayer<Infected, InfectedModel> {
    /** How bright a whole core glows, of full. */
    static final float WHOLE = 0.3F;
    /** How long the white flash of a shattering core lasts, in ticks. */
    static final float FLASH_TICKS = 8;

    private final Function<Infected, InfectedRenderer.Textures> textures;

    /** {@code textures} gives each its own: the glow, and the white of its shattering. */
    public CoreGlowLayer(RenderLayerParent<Infected, InfectedModel> parent, Function<Infected, InfectedRenderer.Textures> textures) {
        super(parent);
        this.textures = textures;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Infected entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        boolean shattered = entity.isShattered();
        float brightness = shattered || entity.dormancy() == Infected.STANDING ? 1 : WHOLE + (1 - WHOLE) * (1 - entity.coreLeft());
        getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(textures.apply(entity).glow())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, grey(brightness));
        if (shattered) {
            float f = 1 - (entity.deathTime + partialTick) / FLASH_TICKS;
            if (f > 0) getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(textures.apply(entity).flash())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, grey(f));
        }
    }

    /** Opaque grey at {@code level}: the glow's own colours scaled by it (the layer adds light, so darker is dimmer). */
    static int grey(float level) {
        int v = Math.round(Math.clamp(level, 0F, 1F) * 255);
        return FastColor.ARGB32.color(255, v, v, v);
    }
}
