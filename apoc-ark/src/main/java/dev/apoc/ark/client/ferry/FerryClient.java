package dev.apoc.ark.client.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerrySeat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** The ferry on the client: its model, renderer and continuous engine sounds. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class FerryClient {
    private FerryClient() {}

    @SubscribeEvent
    static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(FerryRenderer.LAYER, FerryModel::createBodyLayer);
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Ferries.FERRY.get(), FerryRenderer::new);
        event.registerEntityRenderer(Ferries.HULL.get(), NoopRenderer::new);
        event.registerEntityRenderer(Ferries.SEAT.get(), NoopRenderer::new);
    }

    /** No names over the passengers' heads, while it takes them along or the player watches them arrive. */
    @SubscribeEvent
    static void nameTag(RenderNameTagEvent event) {
        if (event.getEntity().getVehicle() instanceof FerrySeat seat && seat.bound() || FerryArrivals.showing()) event.setCanRender(TriState.FALSE);
    }

    @SubscribeEvent
    static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof Ferry ferry)) return;
        var sounds = Minecraft.getInstance().getSoundManager();
        sounds.queueTickingSound(new FerrySound(ferry, Ferries.ENGINE.get(), 0.22f, 0.88f));
        sounds.queueTickingSound(new FerrySound(ferry, Ferries.EXHAUST.get(), 0.07f, 0.63f));
    }
}
