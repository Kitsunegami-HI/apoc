package dev.apoc.mobs.client;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the infected: one model for every archetype, a texture each ({@code textures/entity/infected/<archetype>.png}),
 * and the glow layer on top (the core and its cracks, full-bright).
 */
public class InfectedRenderer extends MobRenderer<Infected, InfectedModel> {
    static final ResourceLocation GLOW = texture("glow");
    private static final Map<Archetype, ResourceLocation> TEXTURES = new EnumMap<>(Archetype.class);

    static {
        for (Archetype a : Archetype.values()) TEXTURES.put(a, texture(a.id()));
    }

    public InfectedRenderer(EntityRendererProvider.Context context) {
        super(context, new InfectedModel(context.bakeLayer(InfectedModel.LAYER)), 0.5F);
        addLayer(new EyesLayer<>(this) {
            private final RenderType glow = RenderType.eyes(GLOW);

            @Override
            public RenderType renderType() {
                return glow;
            }
        });
    }

    @Override
    public ResourceLocation getTextureLocation(Infected entity) {
        return TEXTURES.get(entity.archetype());
    }

    private static ResourceLocation texture(String name) {
        return ApocMobs.id("textures/entity/infected/" + name + ".png");
    }
}
