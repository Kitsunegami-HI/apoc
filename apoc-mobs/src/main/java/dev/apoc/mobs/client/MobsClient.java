package dev.apoc.mobs.client;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.InfectedTypes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client registration: the infected's model layers and renderer. */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
public final class MobsClient {
    private MobsClient() {}

    @SubscribeEvent
    static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(InfectedModel.LAYER, InfectedModel::createBodyLayer);
        event.registerLayerDefinition(InfectedModel.OUTER, InfectedModel::createOuterLayer);
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(InfectedTypes.SHAMBLER.get(), InfectedRenderer::new);
        event.registerEntityRenderer(InfectedTypes.RUNNER.get(), InfectedRenderer::new);
    }
}
