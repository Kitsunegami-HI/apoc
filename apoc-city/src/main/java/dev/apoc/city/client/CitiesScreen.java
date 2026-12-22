package dev.apoc.city.client;

import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.TownProfile;
import java.lang.ref.WeakReference;
import mcjty.lostcities.gui.GuiLCConfig;
import mcjty.lostcities.gui.LostCitySetup;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * The Lost Cities' own screen of profiles ("Cities", as one makes a world) shows what the world will get: it starts on our
 * profile, which is that of a player who never opens it, and one who leaves it on none ("Disabled") gets no towns.
 */
@EventBusSubscriber(modid = ApocCity.MODID, value = Dist.CLIENT)
final class CitiesScreen {
    /** The making of a world it was last put on our profile for; one comes back to the same one from there. */
    private static WeakReference<CreateWorldScreen> making = new WeakReference<>(null);

    private CitiesScreen() {}

    @SubscribeEvent
    static void onOpening(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof CreateWorldScreen screen) || screen == making.get()) return;
        making = new WeakReference<>(screen);
        // One chosen for a world that was not made after all still counts for the next, as it does for The Lost Cities.
        if (LostCitySetup.CLIENT_SETUP.getProfile() == null) LostCitySetup.CLIENT_SETUP.setProfile(TownProfile.NAME);
        TownProfile.none(false);
    }

    @SubscribeEvent
    static void onClosing(ScreenEvent.Closing event) {
        if (event.getScreen() instanceof GuiLCConfig) TownProfile.none(LostCitySetup.CLIENT_SETUP.getProfile() == null);
    }
}
