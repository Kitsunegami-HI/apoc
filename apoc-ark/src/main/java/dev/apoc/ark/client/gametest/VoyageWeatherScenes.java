package dev.apoc.ark.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.camp.Camps;
import dev.apoc.ark.client.ArkSights;
import dev.apoc.ark.client.voyage.CloudCover;
import dev.apoc.ark.client.voyage.VoyageClient;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ark.voyage.Voyages;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the clouds under the deck in clear weather, in rain and in a thunderstorm on the
 * surface below, photographed over the side from the same place on the hull while the ark sails east at its true speed
 * ({@code ./gradlew :apoc-ark:runClient -ParkScenes=voyage_weather}). A default world (seed 1). Pictures go to
 * {@code screenshots/voyage_weather/}, with the weather the client had eased to in the log. The clear one waits for a
 * bank to come by: most of a clear sky has none.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class VoyageWeatherScenes {
    static final String MODE = "voyage_weather";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    /** Ticks aboard before it is ordered off, for the ground below to come; and to let each weather come in before its picture. */
    private static final int WARM_UP = 900, WEATHER_IN = 400, BANK_WAIT = 2400;

    /** A picture, and the weather put on the surface once it is taken: {@code rain}, {@code thunder}. */
    private record Shot(String name, boolean rain, boolean thunder) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("16-clear-side", true, false),
            new Shot("17-rain-side", true, true),
            new Shot("18-thunder-side", false, false));

    private enum Stage { TITLE, LOADING, PREPARING, SAILING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int index, waited, since;
    private static boolean boarded, shoot;
    private static volatile boolean ready;
    private static volatile @Nullable Vec3 eye;

    private VoyageWeatherScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        MinecraftServer server = MC.getSingleplayerServer();
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    ArkConfig.overridePregen(new ArkConfig.Pregen(40, 0));
                    ArkConfig.overrideVoyage(new ArkConfig.Voyage(200, ArkConfig.Voyage.DEFAULT.speed(), ArkConfig.Voyage.DEFAULT.minFlightTicks(),
                            ArkConfig.Voyage.DEFAULT.holdRadius()));
                    MC.getWindow().setWindowed(1280, 720);
                    MC.resizeDisplay();
                    MC.options.enableVsync().set(false);
                    MC.options.framerateLimit().set(260);
                    PodScenes.createWorld(MC, "apoc-ark-voyage-weather", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.level == null || server == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                server.execute(() -> {
                    server.overworld().setDayTime(5000);
                    server.overworld().setWeatherParameters(24000, 0, false, false);
                });
                stage = Stage.PREPARING;
            }
            case PREPARING -> {
                if (!boarded) {
                    boarded = true;
                    server.execute(() -> {
                        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                        ArkTravel.bringAboard(player, ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("scenes"));
                        player.getAbilities().flying = true;
                        player.onUpdateAbilities();
                    });
                }
                server.execute(() -> ready = LandingArea.current(server).filter(a -> LandingPregen.done(server, a) && !Camps.coming(a.centerX(), a.centerZ())).isPresent());
                if (!ready || ++waited < WARM_UP) return;
                server.execute(() -> {
                    ArkConfig.overridePregen(null);
                    LandingArea home = LandingArea.current(server).orElseThrow();
                    Voyages.Order order = Voyages.start(server, home.centerX() + 3000, home.centerZ());
                    LOG.info("apoc-ark voyage_weather: ordered: {}", order.plan().map(Object::toString).orElse(String.valueOf(order.refusal())));
                });
                stage = Stage.SAILING;
                waited = 0;
            }
            case SAILING -> sail(server);
            default -> {}
        }
    }

    private static void sail(MinecraftServer server) {
        VoyagePlan plan = VoyageClient.plan();
        if (plan == null || VoyageClient.time() < plan.departs() + 500) return;
        Vec3 at = eye;
        if (at == null || !MC.level.dimension().equals(ArkDimension.key()) || MC.player.getEyePosition().distanceToSqr(at) > 9) {
            if (waited++ % 60 == 0) server.execute(() -> lookOut(server));
            return;
        }
        // The lookout moves with nothing (the hull stands still); each weather is given time to come in. Clear, it waits
        // (a while at most) for one of the few banks to come by, or there would be nothing to see.
        if (++since >= WEATHER_IN && (index > 0 || bankInView(plan) || since > BANK_WAIT)) shoot = true;
    }

    /** Whether the clouds' cover is thick where the lookout looks, about 20 blocks out from it, in clear weather. */
    private static boolean bankInView(VoyagePlan plan) {
        VoyagePlan.Point p = plan.at(VoyageClient.time());
        Vec3 hull = ArkSights.place().map(place -> Vec3.atBottomCenterOf(place.hull())).orElse(Vec3.ZERO);
        return CloudCover.field(hull.x + p.x() * 3, hull.z + 78 + p.z() * 3) > 0.7;
    }

    /** Over the side to the south, under vanilla's clouds, looking down and out. */
    private static void lookOut(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        ArkPlace place = ArkPlace.current(server).orElseThrow();
        Vec3 hull = Vec3.atBottomCenterOf(place.hull());
        Vec3 from = hull.add(0, -10, 58), d = hull.add(0, -330, 200).subtract(from);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        player.teleportTo(ArkDimension.level(server), from.x, from.y - player.getEyeHeight(), from.z, Set.of(), yaw, pitch);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        eye = from;
    }

    @SubscribeEvent
    static void framePost(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        shoot = false;
        Shot shot = SHOTS.get(index);
        LOG.info("apoc-ark voyage_weather {}: rain {}, thunder {} (eased), the ark over {}", shot.name(), String.format("%.2f", VoyageClient.rain()),
                String.format("%.2f", VoyageClient.thunder()), ArkSights.place().map(VoyageClient::over).orElse(null));
        Path dir = MC.gameDirectory.toPath().resolve("screenshots").resolve(MODE);
        try (NativeImage image = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
            Files.createDirectories(dir);
            image.writeToFile(dir.resolve(shot.name() + ".png"));
        } catch (IOException e) {
            LOG.error("apoc-ark voyage_weather: could not save {}", shot.name(), e);
        }
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> server.overworld().setWeatherParameters(shot.rain() ? 0 : 24000, shot.rain() ? 24000 : 0, shot.rain(), shot.thunder()));
        since = 0;
        if (++index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-ark voyage_weather done: {} pictures in {}", SHOTS.size(), dir);
            MC.stop();
        }
    }
}
