package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.net.ClientBody;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-only housekeeping. */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    /** The body state and the drugs belong to the world just left. */
    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientBody.clear();
        DrugSync.clearClient();
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MedicalItems.SURGERY_BED_SEAT.get(), NoopRenderer::new);
    }
}
