package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.moving.MovingJobs;
import dev.apoc.ark.moving.MovingKind;
import dev.apoc.ark.moving.MovingKinds;
import dev.apoc.ark.moving.MovingState;
import dev.apoc.lib.event.LandingEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): structures that change place, of whatever kinds are asked for, put into the landing
 * area of a default world (seed 1, or {@code -ParkSeed}) by themselves as ever (one of those that share a {@code one_of}), and photographed from their south side and from above
 * ({@code ./gradlew :apoc-ark:runClient -ParkScenes=moving -ParkMoving=apoc_raid:nest_mound,apoc_raid:nest_pit}, with the
 * jars of whichever mods have them in run/mods). The player is on a sortie by then, if apoc-raid is there. Saves {@code
 * apoc-ark-moving_<kind>_<number>_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class MovingScenes {
    static final String MODE = "moving";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final List<ResourceLocation> KINDS = Stream.of(System.getProperty("apoc.ark.scenes.moving", "").split(",")).filter(s -> !s.isBlank()).map(ResourceLocation::parse).toList();
    /** What is to come of itself as somebody comes near has this long to; and the longest all of them are waited for. */
    private static final int SETTLE_TICKS = 160, LONGEST = 20 * 400;
    private static final Minecraft MC = Minecraft.getInstance();

    /** Out from its middle by so many times half its width, and so high over its lowest layer in the open. */
    private record Shot(String name, double out, double up) {}

    private static final List<Shot> SHOTS = List.of(new Shot("afar", 3.6, 9), new Shot("near", 1.7, 5), new Shot("above", 0.9, 24));

    private enum Stage { TITLE, LOADING, WAITING, SHOTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index, one;
    private static volatile List<MovingState.Standing> all = List.of();

    private MovingScenes() {}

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
                    ArkConfig.overridePregen(new ArkConfig.Pregen(40, 0));
                    MC.getWindow().setWindowed(1600, 900);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-moving", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                onServer(p -> {
                    p.server.overworld().setDayTime(6000);
                    p.server.overworld().setWeatherParameters(6000, 0, false, false);
                    var at = p.server.overworld().getSharedSpawnPos();
                    p.teleportTo(p.server.overworld(), at.getX(), at.getY() + 24, at.getZ(), Set.of(), 0, 60);
                    NeoForge.EVENT_BUS.post(new LandingEvent(p, at, ApocArk.id("standard")));
                });
                stage = Stage.WAITING;
                ticks = 0;
            }
            case WAITING -> {
                boolean late = ++ticks >= LONGEST;
                onServer(p -> {
                    List<MovingState.Standing> found = new ArrayList<>();
                    for (ResourceLocation kind : KINDS) found.addAll(MovingState.get(p.server).standing(kind));
                    if (MovingJobs.busy() || !late && KINDS.stream().anyMatch(k -> found.stream().noneMatch(s -> slot(s.kind()).equals(slot(k))))) return;
                    all = found;
                });
                fly();
                // The server's answer comes a little after it is asked.
                if (ticks >= LONGEST + 40 || !all.isEmpty()) {
                    all.forEach(s -> LOG.info("apoc-ark moving scenes: {} at {}, turned {}, {}", s.kind(), s.origin(), s.rotation(), s.box()));
                    if (all.isEmpty()) LOG.warn("apoc-ark moving scenes: none of {} came", KINDS);
                    stage = all.isEmpty() ? Stage.DONE : Stage.SHOTS;
                    ticks = 0;
                    if (all.isEmpty()) MC.stop();
                }
            }
            case SHOTS -> shot(all.get(one), SHOTS.get(index));
            default -> {}
        }
    }

    private static void shot(MovingState.Standing s, Shot shot) {
        BoundingBox box = s.box();
        Vec3 middle = new Vec3((box.minX() + box.maxX() + 1) / 2.0, box.minY(), (box.minZ() + box.maxZ() + 1) / 2.0);
        Direction front = s.rotation().rotate(Direction.SOUTH);
        double out = Math.max(box.getXSpan(), box.getZSpan()) / 2.0 * shot.out();
        Vec3 flat = middle.add(Vec3.atLowerCornerOf(front.getNormal()).scale(out)).add(Vec3.atLowerCornerOf(front.getClockWise().getNormal()).scale(out * 0.3));
        int ground = MC.level == null ? box.minY() : Math.max(box.minY(), MC.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(flat.x), Mth.floor(flat.z)));
        Vec3 eye = new Vec3(flat.x, ground + shot.up(), flat.z), to = new Vec3(middle.x, Math.min(ground, box.maxY()) + 1, middle.z).subtract(eye);
        if (ticks % 20 == 0) onServer(p -> p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), 0, 0));
        fly();
        if (MC.player != null) {
            MC.player.setPos(eye.x, eye.y - MC.player.getEyeHeight(), eye.z);
            MC.player.setYRot((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90);
            MC.player.setXRot((float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
        }
        if (++ticks < SETTLE_TICKS) return;
        Screenshot.grab(MC.gameDirectory, "apoc-ark-moving_" + s.kind().getPath().replace('/', '_') + "_" + one + "_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> {});
        ticks = 0;
        if (++index < SHOTS.size()) return;
        index = 0;
        if (++one < all.size()) return;
        stage = Stage.DONE;
        onServer(p -> MC.execute(() -> {
            LOG.info("apoc-ark moving scenes done");
            MC.stop();
        }));
    }

    /** What only one of comes at a time stands for the others of it. */
    private static ResourceLocation slot(ResourceLocation kind) {
        return MovingKinds.loaded(kind).flatMap(MovingKind::oneOf).orElse(kind);
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> server.getPlayerList().getPlayers().stream().findFirst().ifPresent(act));
    }

    private static void fly() {
        if (MC.player == null) return;
        MC.player.getAbilities().flying = true;
        MC.player.setDeltaMovement(Vec3.ZERO);
    }
}
