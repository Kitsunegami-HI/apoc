package dev.apoc.fx.client;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.client.atmosphere.AtmosphereClient;
import dev.apoc.fx.client.dissolve.Dissolves;
import dev.apoc.fx.client.light.FlashBurstClient;
import dev.apoc.fx.client.light.LocalLights;
import dev.apoc.fx.client.smoke.SmokeClouds;
import dev.apoc.fx.client.title.Titles;
import dev.apoc.fx.client.view.Views;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** The client's game-bus side of apoc-fx: the clock, ending effects, the control lock, the HUD and the GUI layers. */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class FxClientEvents {
    /** Each letterbox bar at full height, as a share of the screen height. */
    private static final float LETTERBOX = 0.11f;
    /** The mouse sensitivity at which vanilla's turn formula (s * 0.6 + 0.2, cubed) gives exactly zero. */
    private static final double NO_TURN = -(double) 0.2F / (double) 0.6F;
    /** In front of every HUD layer, within the GUI's depth range. */
    private static final float COVER_Z = 9000;

    private static boolean locked;

    private FxClientEvents() {}

    @SubscribeEvent
    static void tickStart(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        boolean lock = CameraDirector.active() && !CameraDirector.has(CameraShot.KEEP_CONTROL) && mc.screen == null;
        // As when a screen opens: every key reads as released for the tick, so nothing is walked, attacked or used.
        if (lock) KeyMapping.releaseAll();
        else if (locked) KeyMapping.setAll();
        locked = lock;
    }

    @SubscribeEvent
    static void tickEnd(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        FxClock.tick(mc);
        // Only on ticks the clock counted, or holding the cover would run its timeline backwards.
        ScreenState.tick(mc.screen instanceof ReceivingLevelScreen && mc.level != null && !mc.isPaused());
        if (mc.level != null && !mc.isPaused()) {
            Malaise.tick();
            Views.tick();
            SmokeClouds.tick();
        }
        Dissolves.tick();
        Titles.tick(!hudHidden());
        if (mc.player != null && mc.player.isDeadOrDying()) CameraDirector.stop();
    }

    /** Mouse look does not go through key mappings: zero the turn instead. */
    @SubscribeEvent
    static void turn(CalculatePlayerTurnEvent event) {
        if (locked) {
            event.setMouseSensitivity(NO_TURN);
            event.setCinematicCameraEnabled(false);
        }
    }

    /** Neither does the scroll wheel (the hotbar). */
    @SubscribeEvent
    static void scroll(InputEvent.MouseScrollingEvent event) {
        if (locked) event.setCanceled(true);
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        FxClient.reset();
        Titles.clear();
        AtmosphereClient.reset();
        Dissolves.clear();
        FxClient.clearSmokes();
        FlashBurstClient.clear();
        LocalLights.reset();
        Views.reset();
        CameraView.restore();
    }

    /**
     * Logging in starts clean: a server reconfiguring the client (a proxy moving it to another server) clears the level
     * without logging out, which would otherwise leave a cover frozen over the next login's loading screen.
     */
    @SubscribeEvent
    static void loggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        FxClient.reset();
        Titles.clear();
        AtmosphereClient.reset();
        FxClient.clearSmokes();
        FlashBurstClient.clear();
        LocalLights.reset();
        CameraView.restore();
    }

    /**
     * A new player object: a change of dimension, or a respawn. Changing dimension, the camera shot ends (its points are
     * in the old world) and a cover runs on, so a move to another dimension can happen while it is full. Respawning
     * after a death, everything ends: a long blur or cover is not carried into the next life.
     */
    @SubscribeEvent
    static void clone(ClientPlayerNetworkEvent.Clone event) {
        if (respawn || event.getOldPlayer().isDeadOrDying()) {
            FxClient.reset();
            // The server forgets whom it sent its smoke to on a respawn and sends again to whoever is near: a cloud
            // kept here past that would never hear that it was taken away early.
            FxClient.clearSmokes();
            FlashBurstClient.clear();
        } else {
            FxClient.changeLevel();
        }
        respawn = false;
        CameraView.restore();
    }

    /** Whether the next new player object is a respawn (not a change of dimension): told by the respawn packet. */
    private static boolean respawn;

    /** Called with each respawn packet, before the Clone event it leads to (from a mixin). */
    public static void respawning(boolean isRespawn) {
        respawn = isRespawn;
    }

    /**
     * The "loading terrain" screen of a change of dimension is drawn over the world and the HUD: the cover goes over
     * it too, so a cover that is full when the player is moved stays full until the new world shows.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void coverLoadingScreen(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof ReceivingLevelScreen)) return;
        drawCover(event.getGuiGraphics());
        Titles.drawOver(event.getGuiGraphics());
    }

    /** While a shot hides the HUD, every layer stays off; the letterbox and the cover are drawn around them. */
    @SubscribeEvent
    static void hideLayers(RenderGuiLayerEvent.Pre event) {
        if (hudHidden()) event.setCanceled(true);
    }

    /** The letterbox, under every layer (so a kept HUD sits on it), and there with the HUD hidden (F1) too. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void letterbox(RenderGuiEvent.Pre event) {
        if (!CameraDirector.has(CameraShot.LETTERBOX)) return;
        GuiGraphics g = event.getGuiGraphics();
        int bar = Mth.ceil(g.guiHeight() * LETTERBOX * CameraDirector.weight());
        if (bar <= 0) return;
        g.fill(0, 0, g.guiWidth(), bar, 0xFF000000);
        g.fill(0, g.guiHeight() - bar, g.guiWidth(), g.guiHeight(), 0xFF000000);
    }

    /** The cover, over everything the GUI draws; and the title cards over that. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void cover(RenderGuiEvent.Post event) {
        drawCover(event.getGuiGraphics());
        Titles.drawOver(event.getGuiGraphics());
    }

    private static void drawCover(GuiGraphics g) {
        Timed<ScreenCover> cover = ScreenState.cover();
        if (cover == null) return;
        float w = cover.weight();
        if (w <= 0) return;
        int alpha = Mth.clamp(Math.round(w * 255), 0, 255);
        // The HUD's layers stack towards the viewer (each a step further along z): go in front of all of them.
        g.pose().pushPose();
        g.pose().translate(0, 0, COVER_Z);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24 | (cover.effect().rgb() & 0xFFFFFF));
        g.pose().popPose();
    }

    /** Whether a shot or a cover hides the HUD. */
    private static boolean hudHidden() {
        return CameraDirector.active() && !CameraDirector.has(CameraShot.KEEP_HUD) || coverFull();
    }

    private static boolean coverFull() {
        Timed<ScreenCover> cover = ScreenState.cover();
        return cover != null && cover.weight() >= 1;
    }
}
