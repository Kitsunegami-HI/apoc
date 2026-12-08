package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.search.SearchMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** apoc-raid's client side: the screens for its menus. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: RegisterMenuScreensEvent is a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RaidClient {
    private RaidClient() {}

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        for (var type : SearchMenu.TYPES) event.register(type.get(), SearchScreen::new);
    }
}
