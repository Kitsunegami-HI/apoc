package dev.apoc.trade.compat.tacz;

import com.tacz.guns.client.gui.GunSmithTableScreen;
import dev.apoc.trade.client.LockedRecipe;
import dev.apoc.trade.compat.GunMods;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The screen of TaCZ's benches: a lock over the button that makes a thing, when the player may not, with the reason on hover. */
public final class GunTableScreens {
    /** Where that button is in TaCZ's screen. */
    private static final int X = 289, Y = 162, WIDTH = 48, HEIGHT = 18;
    /** The recipe the player has picked, which it keeps to itself. */
    private static Field picked;

    private GunTableScreens() {}

    public static void init() {
        try {
            picked = GunSmithTableScreen.class.getDeclaredField("selectedRecipe");
            picked.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            GunMods.unlinked("tacz", e);
            return;
        }
        NeoForge.EVENT_BUS.addListener(GunTableScreens::onRender);
    }

    private static void onRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof GunSmithTableScreen screen)) return;
        try {
            if (!(picked.get(screen) instanceof RecipeHolder<?> recipe)) return;
            List<Component> why = LockedRecipe.why(screen.getMenu(), recipe.id());
            if (why.isEmpty()) return;
            LockedRecipe.drawLock(event.getGuiGraphics(), screen.getGuiLeft() + X, screen.getGuiTop() + Y, WIDTH, HEIGHT, why, event.getMouseX(), event.getMouseY());
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }
}
