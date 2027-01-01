package dev.apoc.companion.client;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.client.render.CompanionModels;
import dev.apoc.companion.client.render.CompanionRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** Her renderer, her models (read on every resource reload), her equipment screen and her screen at her stall. */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class CompanionClient {
    private CompanionClient() {}

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ApocCompanion.COMPANION.get(), CompanionRenderer::new);
        event.registerEntityRenderer(ApocCompanion.FALLEN.get(), CompanionRenderer::new);
    }

    @SubscribeEvent
    static void reloads(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new CompanionModels());
    }

    @SubscribeEvent
    static void screens(RegisterMenuScreensEvent event) {
        event.register(ApocCompanion.MENU.get(), CompanionScreen::new);
        event.register(ApocCompanion.RECRUIT_MENU.get(), RecruitScreen::new);
    }
}
