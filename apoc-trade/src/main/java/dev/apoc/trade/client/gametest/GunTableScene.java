package dev.apoc.trade.client.gametest;

import com.tacz.guns.client.gui.GunSmithTableScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** The scene at TaCZ's bench; touched only with TaCZ installed. */
final class GunTableScene {
    private GunTableScene() {}

    /** Picks the minigun; where the button is that makes it, in GUI pixels. */
    static double[] pick(Minecraft mc) {
        if (!(mc.screen instanceof GunSmithTableScreen screen)) throw new IllegalStateException("no bench is open: " + mc.screen);
        screen.getMenu().requestRecipeSelection(ResourceLocation.parse("tacz:gun/minigun"));
        screen.init();
        return new double[] {screen.getGuiLeft() + 289 + 24, screen.getGuiTop() + 162 + 9};
    }
}
