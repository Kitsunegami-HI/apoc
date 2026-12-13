package dev.apoc.ark.client.raid;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.raid.ArkRaids;
import net.minecraft.client.model.PhantomModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.PhantomRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.Phantom;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * The air raider ({@code ArkRaids.RAIDER}) on vanilla's phantom shape, with apoc-ark's own paint (tools/art's
 * raider.py): its texture, and its spell core, cracks and eyes lit on a glow layer in place of the phantom's eyes.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public class RaiderRenderer extends PhantomRenderer {
    private static final ResourceLocation TEXTURE = ApocArk.id("textures/entity/raider.png");
    private static final RenderType GLOW = RenderType.eyes(ApocArk.id("textures/entity/raider_glow.png"));

    public RaiderRenderer(EntityRendererProvider.Context context) {
        super(context);
        layers.clear();
        addLayer(new EyesLayer<>(this) {
            @Override
            public RenderType renderType() {
                return GLOW;
            }
        });
    }

    @Override
    public ResourceLocation getTextureLocation(Phantom raider) {
        return TEXTURE;
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArkRaids.RAIDER.get(), RaiderRenderer::new);
    }
}
