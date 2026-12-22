package dev.apoc.anomaly.client;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.Anomalies;
import dev.apoc.anomaly.marker.Markers;
import dev.apoc.anomaly.place.FloatingPiece;
import dev.apoc.anomaly.relic.Glow;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.fx.client.light.Flicker;
import dev.apoc.fx.client.light.LocalLight;
import dev.apoc.fx.client.light.LocalLights;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** apoc-anomaly's client side: its renderers, and what tells of an anomaly near ({@link AnomalySigns}). */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: these are mod-bus events
@EventBusSubscriber(modid = ApocAnomaly.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AnomalyClient {
    private AnomalyClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(AnomalySigns::setup);
        event.enqueueWork(SealingCases::setup);
        Beacons.setup();
        LocalLights.register(Glow.LIGHT.get(), state -> new LocalLight(state.getValue(Glow.Light.TINT).color, state.getValue(Glow.Light.TINT) == Glow.Tint.WHITE ? 0 : 0.38f,
                Math.max(1, state.getValue(Glow.Light.LEVEL)), Flicker.STEADY, 0.2f));
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Anomalies.ENTITY.get(), AnomalyRenderer::new);
        event.registerEntityRenderer(FloatingPiece.TYPE.get(), FloatingPieceRenderer::new);
        event.registerEntityRenderer(RelicItems.LYING.get(), ItemEntityRenderer::new);
        event.registerEntityRenderer(RelicItems.THROWN_BOLT.get(), context -> new ThrownItemRenderer<>(context, 0.7f, false));
        event.registerBlockEntityRenderer(Markers.ANOMALY_ENTITY.get(), context -> new MarkerRenderer<>(Markers.ANOMALY_ITEM, 0.3f, 1, 0.9f));
        event.registerBlockEntityRenderer(Markers.RELIC_ENTITY.get(), context -> new MarkerRenderer<>(Markers.RELIC_ITEM, 1, 0.85f, 0.3f));
    }

    @SubscribeEvent
    static void extensions(RegisterClientExtensionsEvent event) {
        RelicLooks.register(event);
    }

    @SubscribeEvent
    static void colors(RegisterColorHandlersEvent.Item event) {
        SealingCases.colors(event);
    }

    @SubscribeEvent
    static void sounds(SoundEngineLoadEvent event) {
        Muffled.loaded(event);
    }
}
