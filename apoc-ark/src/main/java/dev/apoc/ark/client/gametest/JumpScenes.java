package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): jumping off the ark as the jumper sees it, a picture every tick
 * ({@code ./gradlew :apoc-ark:runClient -ParkScenes=jump}). A default world (seed 1); the player, in survival, is
 * brought aboard, waits on the deck while the ground below is drawn, then is put under the hull a few blocks above the
 * line, looking down, and falls. Pictures from then until {@value #AFTER} ticks after coming down,
 * {@code screenshots/jump_<n>.png}; where they are, how fast they move, what screen is up and whether their chunk has
 * come, each tick, in the log.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class JumpScenes {
    static final String MODE = "jump";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    /** Ticks: in the world, then on the deck, before the fall; and filming after coming down. */
    private static final int SETTLE = 100, ABOARD = 300, AFTER = 60;
    /** How far above the line the player is put, and out from the hull's middle. */
    private static final int ABOVE = 6, OUT = 30;
    private static final Minecraft MC = Minecraft.getInstance();

    private enum Stage { TITLE, LOADING, SETTLING, ABOARD, FILMING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frame, down;

    private JumpScenes() {}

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
                    MC.getWindow().setWindowed(1280, 720);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-jump", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                stage = Stage.SETTLING;
            }
            case SETTLING -> {
                if (++ticks < SETTLE) return;
                ticks = 0;
                onServer(JumpScenes::board);
                stage = Stage.ABOARD;
            }
            case ABOARD -> {
                if (++ticks < ABOARD) return;
                onServer(JumpScenes::putOver);
                stage = Stage.FILMING;
            }
            case FILMING -> {
                Screenshot.grab(MC.gameDirectory, String.format("%s_%03d.png", MODE, frame++), MC.getMainRenderTarget(), m -> {});
                boolean chunk = MC.level != null && MC.player != null && MC.level.hasChunk(MC.player.getBlockX() >> 4, MC.player.getBlockZ() >> 4);
                LOG.info("apoc-ark jump {}: {} at {} moving {}, screen {}, chunk {}", frame - 1, MC.level == null ? "-" : MC.level.dimension().location(),
                        MC.player == null ? "-" : MC.player.position(), MC.player == null ? "-" : MC.player.getDeltaMovement(),
                        MC.screen == null ? "none" : MC.screen.getClass().getSimpleName(), chunk);
                if (MC.level != null && MC.level.dimension() == Level.OVERWORLD && ++down > AFTER) {
                    stage = Stage.DONE;
                    LOG.info("apoc-ark jump: {} pictures", frame);
                    MC.stop();
                }
            }
            default -> {}
        }
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Noon, clear sky; the player, in survival, aboard in the arrivals hall. */
    private static void board(ServerPlayer player) {
        MinecraftServer server = player.server;
        server.overworld().setDayTime(6000);
        server.overworld().setWeatherParameters(6000, 0, false, false);
        player.setGameMode(GameType.SURVIVAL);
        ArkState.Spot arrivals = ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(() -> new IllegalStateException("no arrivals hall: is the hull placed?"));
        if (!ArkTravel.bringAboard(player, arrivals, ApocArk.id("scenes"))) throw new IllegalStateException("could not bring the player aboard");
    }

    /** Under the hull, {@value #ABOVE} blocks above the line, looking down and west. */
    private static void putOver(ServerPlayer player) {
        MinecraftServer server = player.server;
        ArkPlace place = ArkPlace.current(server).orElseThrow(() -> new IllegalStateException("the ark is over nothing"));
        BlockPos hull = place.hull();
        int line = ArkHull.box(server).orElseThrow().minY() - ArkConfig.jumpDepth();
        player.teleportTo(ArkDimension.level(server), hull.getX() + OUT + 0.5, line + ABOVE, hull.getZ() + 0.5, Set.of(), 90, 60);
        LOG.info("apoc-ark jump: the player is at {} aboard, the line at y {}; the ark over {}", player.position(), line, place.over());
    }
}
