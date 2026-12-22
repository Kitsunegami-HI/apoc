package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.moving.MovingJobs;
import dev.apoc.ark.moving.MovingKinds;
import dev.apoc.ark.moving.MovingState;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the stall put in the landing area by itself ({@code ./gradlew :apoc-ark:runClient
 * -ParkScenes=stall}, with the jars of apoc-trade, apoc-companion, apoc-gear and apoc-mobs in {@code apoc-ark/run/mods}),
 * in a default world (seed 1), at noon: from afar, over its nose on the shop side, and at its counter, where its
 * shopkeeper keeps shop. Pictures go to {@code screenshots/apoc-ark-stall_<shot>.png}; the log says where it is.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class StallScenes {
    static final String MODE = "stall";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final int SETTLE_TICKS = 120;
    private static final Minecraft MC = Minecraft.getInstance();

    /**
     * A picture, the eye {@code out} blocks out to the shop side, {@code ahead} ahead of the nose and {@code up} over the
     * pad from the middle of the stall, looking at its middle {@code look} blocks up.
     */
    private record Shot(String name, double out, double ahead, double up, double look) {}

    private static final List<Shot> SHOTS = List.of(new Shot("afar", 9, 9, 22, 1.0), new Shot("counter", 4.5, 0.5, 1.7, 1.8));

    private enum Stage { TITLE, LOADING, WAITING, SHOTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index;
    private static volatile @Nullable MovingState.Standing stall;

    private StallScenes() {}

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
                    PodScenes.createWorld(MC, "apoc-ark-stall", true);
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
                    p.teleportTo(p.server.overworld(), at.getX(), at.getY() + 20, at.getZ(), Set.of(), 0, 60);
                });
                stage = Stage.WAITING;
            }
            case WAITING -> {
                onServer(p -> {
                    if (!MovingJobs.busy()) MovingState.get(p.server).standing(MovingKinds.STALL).stream().findFirst().ifPresent(s -> stall = s);
                });
                fly();
                if (stall != null) {
                    LOG.info("apoc-ark stall scenes: the stall stands at {}, turned {}, box {}", stall.origin(), stall.rotation(), stall.box());
                    stage = Stage.SHOTS;
                    ticks = 0;
                }
            }
            case SHOTS -> shot(SHOTS.get(index));
            default -> {}
        }
    }

    private static void shot(Shot shot) {
        MovingState.Standing s = stall;
        BoundingBox box = s.box();
        // The template's nose is to its north, its shop side (the lane) to its west: turned as the stall is.
        Direction nose = s.rotation().rotate(Direction.NORTH), side = s.rotation().rotate(Direction.WEST);
        Vec3 middle = new Vec3((box.minX() + box.maxX() + 1) / 2.0, box.minY(), (box.minZ() + box.maxZ() + 1) / 2.0);
        Vec3 eye = middle.add(Vec3.atLowerCornerOf(side.getNormal()).scale(shot.out())).add(Vec3.atLowerCornerOf(nose.getNormal()).scale(shot.ahead()))
                .add(0, shot.up(), 0);
        if (ticks == 0) onServer(p -> p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), 0, 0));
        fly();
        if (MC.player != null) {
            Vec3 to = middle.add(0, shot.look(), 0).subtract(eye);
            MC.player.setPos(eye.x, eye.y - MC.player.getEyeHeight(), eye.z);
            MC.player.setYRot((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90);
            MC.player.setXRot((float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
        }
        if (++ticks < SETTLE_TICKS) return;
        Screenshot.grab(MC.gameDirectory, "apoc-ark-stall_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> {});
        ticks = 0;
        if (++index < SHOTS.size()) return;
        stage = Stage.DONE;
        onServer(p -> MC.execute(() -> {
            LOG.info("apoc-ark stall scenes done");
            MC.stop();
        }));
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
