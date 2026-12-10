package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.map.client.FarTerrain;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): pictures of the ark from the ground and of the ground from the ark, to check by
 * eye that apoc-ark tells apoc-map what to draw and where ({@code ./gradlew :apoc-ark:runClient -ParkScenes=sights}).
 * A default world (seed 1) is created; once the landing area is ready the player is taken round: on the ground (as
 * logged in, after coming back down, after dying, after the ark's anchor moved) and aboard. Each picture is
 * {@code screenshots/apoc-ark-sight_<name>.png}, with what apoc-map was showing in the log; a sight that never appears
 * is logged as missing, and photographed all the same.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class SightScenes {
    static final String MODE = "sights";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    /** Ticks for chunks, tiles and meshes to arrive before a picture, and how long to wait for a sight at most. */
    private static final int SETTLE_TICKS = 200, GIVE_UP_TICKS = 1200;
    private static final int RESEND_TICKS = 60;
    /** How far the anchor is moved, east, for the last picture. */
    private static final int MOVE = 400;

    /** Something done on the server before going to a lookout. */
    private enum First { NOTHING, DIE, MOVE_ANCHOR }

    /**
     * A lookout.
     *
     * @param aboard whether it is aboard, {@code eye} and {@code target} then relative to the hull's bottom middle; or on
     *               the ground, relative to the anchor's column, the eye that far over the ground there and the target
     *               over the ground the ark shows over
     */
    private record Sight(String name, boolean aboard, Vec3 eye, Vec3 target, First first) {}

    private static final List<Sight> SIGHTS = List.of(
            new Sight("ground_near", false, new Vec3(0, 12, 260), new Vec3(0, 0, 0), First.NOTHING),
            new Sight("ground_far", false, new Vec3(0, 12, 800), new Vec3(0, 0, 0), First.NOTHING),
            new Sight("aboard_rail", true, new Vec3(0, 5, 37), new Vec3(0, -330, 180), First.NOTHING),
            new Sight("aboard_below", true, new Vec3(0, -20, 70), new Vec3(0, -330, 70.5), First.NOTHING),
            new Sight("ground_back", false, new Vec3(0, 12, 260), new Vec3(0, 0, 0), First.NOTHING),
            new Sight("ground_respawned", false, new Vec3(200, 12, 200), new Vec3(0, 0, 0), First.DIE),
            new Sight("ground_moved", false, new Vec3(0, 12, 260), new Vec3(0, 0, 0), First.MOVE_ANCHOR));

    private enum Stage { TITLE, LOADING, PREPARING, SIGHTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int index, ticks, waited;
    /** Whether this sight's {@link First} has been done, and the camera sent. */
    private static boolean begun;
    private static volatile boolean ready;
    /** Where the camera was sent, once the server has worked it out. */
    private static volatile @Nullable Vec3 sent;
    private static boolean shoot;

    private SightScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    PodScenes.createWorld(mc, "apoc-ark-sights", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    server.overworld().setDayTime(6000);
                    server.overworld().setWeatherParameters(6000, 0, false, false);
                });
                LOG.info("apoc-ark sights: the world is {}", server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize());
                stage = Stage.PREPARING;
            }
            case PREPARING -> {
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> ready = LandingPregen.progress().map(p -> p.phase() == LandingPregen.Phase.READY).orElse(false));
                if (ready) stage = Stage.SIGHTS;
            }
            case SIGHTS -> sight(mc, SIGHTS.get(index));
            default -> {}
        }
    }

    private static void sight(Minecraft mc, Sight sight) {
        MinecraftServer server = mc.getSingleplayerServer();
        waited++;
        if (!begun) {
            begun = true;
            ticks = 0;
            waited = 0;
            sent = null;
            LOG.info("apoc-ark sight {}", sight.name());
            server.execute(() -> first(server, sight.first()));
            return;
        }
        if (mc.player.isDeadOrDying()) {
            mc.player.respawn();
            return;
        }
        Vec3 at = sent;
        if (at == null || mc.level.dimension() != (sight.aboard() ? ArkDimension.key() : server.overworld().dimension())
                || mc.player.getEyePosition().distanceToSqr(at) > 4) {
            // A moment for what was done first; and sent again if the teleport was lost while the client was settling in.
            if (waited % RESEND_TICKS == 0) server.execute(() -> go(server, sight));
            ticks = 0;
            return;
        }
        ticks++;
        boolean seen = sight.aboard() ? FarTerrain.lastQuads() > 0 : FarTerrain.lastSilhouetteQuads() > 0;
        if (ticks >= SETTLE_TICKS && (seen || ticks >= GIVE_UP_TICKS)) shoot = true;
    }

    private static void first(MinecraftServer server, First first) {
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        if (first == First.DIE) {
            player.kill();
        } else if (first == First.MOVE_ANCHOR) {
            BlockPos spawn = server.overworld().getSharedSpawnPos();
            server.overworld().setDefaultSpawnPos(spawn.east(MOVE), 0);
        }
    }

    private static void go(MinecraftServer server, Sight sight) {
        ArkPlace place = ArkPlace.current(server).orElseThrow(() -> new IllegalStateException("no ark to see"));
        LandingArea area = LandingArea.current(server).orElseThrow();
        ServerLevel level = sight.aboard() ? ArkDimension.level(server) : server.overworld();
        Vec3 eye, target;
        if (sight.aboard()) {
            Vec3 hull = Vec3.atBottomCenterOf(place.hull());
            eye = hull.add(sight.eye());
            target = hull.add(sight.target());
        } else {
            int x = area.centerX() + (int) sight.eye().x, z = area.centerZ() + (int) sight.eye().z;
            level.getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
            eye = new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + sight.eye().y, z + 0.5);
            // A little under the ark, so that the ground shows too.
            target = Vec3.atBottomCenterOf(place.over()).add(sight.target()).subtract(0, 60, 0);
        }
        Vec3 d = target.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive()) return;
            if (p.level() != level) TravelPermit.grant(p, level.dimension(), RESEND_TICKS, ApocArk.id("scenes"));
            p.teleportTo(level, eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), yaw, pitch);
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
        }
        sent = eye;
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        shoot = false;
        Minecraft mc = Minecraft.getInstance();
        Sight sight = SIGHTS.get(index);
        boolean silhouette = FarTerrain.shownSilhouettes().stream().anyMatch(s -> s.id().equals(ArkHull.SILHOUETTE));
        // On the ground, the meshes of the ground seen from the ark are freed.
        boolean right = sight.aboard() ? FarTerrain.shown() != null && FarTerrain.lastQuads() > 0 && !silhouette
                : FarTerrain.shown() == null && FarTerrain.meshBytes() == 0 && silhouette && FarTerrain.lastSilhouetteQuads() > 0;
        LOG.info("apoc-ark sight {}: {}; the ground {} ({} quads, {} KB), silhouettes {} ({} quads), {} us a frame", sight.name(), right ? "seen" : "MISSING",
                FarTerrain.shown(), FarTerrain.lastQuads(), FarTerrain.meshBytes() / 1024, FarTerrain.shownSilhouettes(), FarTerrain.lastSilhouetteQuads(), FarTerrain.lastMicros());
        String name = "apoc-ark-sight_" + sight.name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> LOG.info("apoc-ark sight {}: {}", name, message.getString()));
        begun = false;
        if (++index >= SIGHTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-ark sights done: {} pictures in {}", SIGHTS.size(), mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
        }
    }
}
