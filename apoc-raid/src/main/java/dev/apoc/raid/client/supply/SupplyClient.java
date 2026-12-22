package dev.apoc.raid.client.supply;

import dev.apoc.raid.supply.Flyover;
import dev.apoc.raid.supply.Supplies;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** What the client has of supply drops: how a crate looks, and the plane that is heard. */
public final class SupplyClient {
    private SupplyClient() {}

    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Supplies.CRATE.get(), SupplyCrateRenderer::new);
    }

    public static void models(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(SupplyCrateRenderer.LAYER, SupplyCrateModel::createBodyLayer);
        event.registerLayerDefinition(SupplyCrateRenderer.POD_LAYER, SupplyPodModel::createBodyLayer);
    }

    public static void setup() {
        Flyover.clientHandler = PlaneSound::play;
    }
}
