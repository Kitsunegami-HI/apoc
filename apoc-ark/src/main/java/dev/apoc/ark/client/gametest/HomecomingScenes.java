package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.client.ferry.HomecomingScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only ({@code ./gradlew :apoc-ark:runClient -ParkScenes=homecoming}): the end of a story, from its first black to
 * the world again, a picture every {@link #EVERY} ticks in {@code screenshots/homecoming_<tick>.png}, and how long its frames took.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class HomecomingScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.ark.scenes", "").equals("homecoming");
    private static final int SETTLE = 120, EVERY = Integer.getInteger("apoc.ark.scenes.every", 4), AFTER = 40;
    private static final Minecraft MC = Minecraft.getInstance();

    private enum Stage { TITLE, LOADING, PLAYING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, after;

    private HomecomingScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    if (EVERY > 1) MC.getWindow().setWindowed(1920, 1080);
                    else MC.getWindow().setWindowed(1280, 720);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-homecoming", false);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || ++ticks < SETTLE) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                ticks = 0;
                stage = Stage.PLAYING;
                HomecomingScreen.play(true);
            }
            case PLAYING -> {
                if (ticks++ % EVERY == 0) Screenshot.grab(MC.gameDirectory, String.format("homecoming_%04d.png", ticks - 1), MC.getMainRenderTarget(), said -> {});
                if (ticks % 20 == 0) LOG.info("HOMECOMING {} s: {} frames a second", ticks / 20, MC.getFps());
                if (MC.screen instanceof HomecomingScreen || ++after < AFTER) return;
                stage = Stage.DONE;
                LOG.info("HOMECOMING done after {} ticks", ticks);
                MC.stop();
            }
            default -> {}
        }
    }
}
