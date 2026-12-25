package dev.apoc.facility.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.client.ShaderPacks;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;

/**
 * How smoke and steam are drawn: from the particles' sheet, with depth tested but not written, or their overlapping parts would cut each other off. Not with the game's
 * particle shader: that leaves out what is thinner than a tenth, and each puff would have an edge; but as a translucent block, so every vertex needs a normal too. Under
 * a shader pack it has to be the particles' own.
 */
public final class SoftSheet {
    public static final ParticleRenderType SOFT = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textures) {
            RenderSystem.depthMask(false);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            if (!ShaderPacks.inUse()) {
                RenderSystem.setShader(GameRenderer::getRendertypeTranslucentShader);
                return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            }
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public String toString() {
            return "apoc_facility:soft";
        }
    };

    private SoftSheet() {}
}
