package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.sortie.SortieSummary;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** apoc-raid's client side: the screens for its menus, the sortie summary, and how corpses look. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: these are mod-bus events
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RaidClient {
    private RaidClient() {}

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        for (var type : SearchMenu.TYPES) event.register(type.get(), SearchScreen::new);
    }

    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Corpses.TYPE.get(), CorpseRenderer::new);
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        SortieSummary.clientHandler = summary -> Minecraft.getInstance().setScreen(new SummaryScreen(summary));
    }
}
