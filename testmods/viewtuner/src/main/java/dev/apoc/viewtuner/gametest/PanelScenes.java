package dev.apoc.viewtuner.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.client.gametest.FxScenes;
import dev.apoc.fx.client.gametest.ViewScenes;
import dev.apoc.fx.client.view.View;
import dev.apoc.viewtuner.Sheet;
import dev.apoc.viewtuner.Tuning;
import dev.apoc.viewtuner.TunerScreen;
import dev.apoc.viewtuner.ViewTuner;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import org.slf4j.Logger;

/** Development only: the panel in a small window, and in a big one with everything big; after apoc-fx's own scenes ({@link FxScenes}). */
@EventBusSubscriber(modid = ViewTuner.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class PanelScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int WAIT = 70;

    private PanelScenes() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        FxScenes.add("panel_small", () -> panel(854, 480, 2, "old_binocular", 0), WAIT);
        FxScenes.add("panel_big", () -> panel(1920, 1080, 4, "white_phosphor", 14), WAIT);
        // Where things are on the panel is settled when it is next drawn: one for that, one to use it.
        FxScenes.add("panel_top", () -> Minecraft.getInstance().screen.mouseScrolled(40, 100, 0, 100), 5);
        FxScenes.add("panel_use", PanelScenes::use, 20);
        FxScenes.add("panel_compare", PanelScenes::compare, 20);
    }

    private static void panel(int width, int height, int scale, String view, int down) {
        Minecraft mc = Minecraft.getInstance();
        ViewScenes.through(view);
        Tuning.choose(view);
        Tuning.night(true);
        mc.getWindow().setWindowed(width, height);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
        TunerScreen screen = new TunerScreen();
        mc.setScreen(screen);
        screen.mouseScrolled(40, 100, 0, -down);
    }

    /** Uses the panel as one would, but for the clipboard, which is whoever sits there's; logs what did not do what it should. */
    private static void use() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.screen;
        if (!(screen instanceof TunerScreen)) {
            LOG.error("viewtuner: no panel to use");
            return;
        }
        float before = size();
        double y = 84; // the third row: the size of the circles
        screen.mouseClicked(60, y, 0);
        float clicked = size();
        check("a click on a slider sets it", clicked != before);
        screen.mouseDragged(90, y, 0, 30, 0);
        screen.mouseReleased(90, y, 0);
        check("dragging it goes on", size() > clicked);
        press(screen, 20, 28);
        check("the defaults come back", size() == before);
        press(screen, 20, 10);
        Path file = mc.gameDirectory.toPath().resolve("apoc_viewtuner").resolve(Tuning.chosen() + ".json");
        try {
            check("what is exported is what is set", Sheet.read(Files.readString(file)).equals(Tuning.sheet(Tuning.chosen())));
        } catch (Exception e) {
            LOG.error("viewtuner: nothing exported", e);
        }
    }

    private static float size() {
        return Tuning.sheet(Tuning.chosen()).get(View.RADIUS);
    }

    private static void press(Screen screen, double x, double fromBottom) {
        screen.mouseClicked(x, screen.height - fromBottom, 0);
        screen.mouseReleased(x, screen.height - fromBottom, 0);
    }

    private static void check(String what, boolean so) {
        if (so) LOG.info("viewtuner: {}: yes", what);
        else LOG.error("viewtuner: {}: NO", what);
    }

    /** The button for it held down. */
    private static void compare() {
        Screen screen = Minecraft.getInstance().screen;
        if (screen != null) screen.mouseClicked(screen.width / 5.0, screen.height - 10, 0);
    }
}
