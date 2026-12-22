package dev.apoc.raid.client.supply;

import dev.apoc.fx.client.beam.LightBeams;
import dev.apoc.raid.extraction.ExtractionBeacons;
import dev.apoc.raid.supply.Flyover;
import dev.apoc.raid.supply.Supplies;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** What the client has of supply drops (how a crate looks, and the plane that is heard) and of the extraction beacon. */
public final class SupplyClient {
    private SupplyClient() {}

    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Supplies.CRATE.get(), SupplyCrateRenderer::new);
        event.registerEntityRenderer(ExtractionBeacons.LIT.get(), LitBeaconRenderer::new);
    }

    public static void models(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(SupplyCrateRenderer.LAYER, SupplyCrateModel::createBodyLayer);
        event.registerLayerDefinition(SupplyCrateRenderer.POD_LAYER, SupplyPodModel::createBodyLayer);
        event.registerLayerDefinition(LitBeaconRenderer.LAYER, BeaconModel::createBodyLayer);
    }

    public static void setup() {
        Flyover.clientHandler = PlaneSound::play;
        LightBeams.register(LitBeaconRenderer::beams);
    }
}
