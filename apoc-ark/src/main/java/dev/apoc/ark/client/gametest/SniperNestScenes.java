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
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the moving high-ground sniper nest placed by itself in a default world (seed 1)
 * at noon ({@code ./gradlew :apoc-ark:runClient -ParkScenes=sniper_nest}), with Alpha Wolf spawned at the parapet.
 * Captures {@code apoc-ark-sniper_nest_afar.png}, {@code _front.png}, and {@code _inside.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class SniperNestScenes {
    static final String MODE = "sniper_nest";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final int SETTLE_TICKS = 100;
    private static final Minecraft MC = Minecraft.getInstance();

    private record Shot(String name, double ahead, double right, double up, double look) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("afar", 13.0, 8.5, 11.0, 1.0),
            new Shot("front", 6.2, 2.8, 2.1, 1.35),
            new Shot("inside", -5.2, -1.6, 2.3, 1.1));

    private enum Stage { TITLE, LOADING, WAITING, SHOTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index;
    private static volatile @Nullable MovingState.Standing nest;

    private SniperNestScenes() {}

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
                    PodScenes.createWorld(MC, "apoc-ark-sniper_nest", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                onServer(p -> {
                    // Alpha Wolf is a Monster entity; switch away from Peaceful before placement (mob spawning remains off).
                    p.server.setDifficulty(Difficulty.NORMAL, true);
                    p.server.overworld().setDayTime(6000);
                    p.server.overworld().setWeatherParameters(6000, 0, false, false);
                    var at = p.server.overworld().getSharedSpawnPos();
                    p.teleportTo(p.server.overworld(), at.getX(), at.getY() + 24, at.getZ(), Set.of(), 0, 60);
                });
                stage = Stage.WAITING;
            }
            case WAITING -> {
                onServer(p -> {
                    if (!MovingJobs.busy()) MovingState.get(p.server).standing(MovingKinds.SNIPER_NEST).stream().findFirst().ifPresent(n -> {
                        nest = n;
                        var level = p.server.getLevel(n.dimension());
                        if (level != null) {
                            LOG.info("apoc-ark sniper_nest scenes: placed at {}, turned {}, biome {}, occupants {}",
                                    n.origin(), n.rotation(), level.getBiome(n.origin()).getRegisteredName(), n.occupants().size());
                        }
                    });
                });
                fly();
                if (nest != null) {
                    stage = Stage.SHOTS;
                    ticks = 0;
                }
            }
            case SHOTS -> shot(SHOTS.get(index));
            default -> {}
        }
    }

    private static void shot(Shot shot) {
        MovingState.Standing n = nest;
        BoundingBox box = n.box();
        Direction front = n.rotation().rotate(Direction.NORTH);
        Direction right = front.getClockWise();
        Vec3 middle = new Vec3((box.minX() + box.maxX() + 1) / 2.0, box.minY(), (box.minZ() + box.maxZ() + 1) / 2.0);
        Vec3 eye = middle.add(Vec3.atLowerCornerOf(front.getNormal()).scale(shot.ahead()))
                .add(Vec3.atLowerCornerOf(right.getNormal()).scale(shot.right()))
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
        Screenshot.grab(MC.gameDirectory, "apoc-ark-sniper_nest_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> {});
        ticks = 0;
        if (++index < SHOTS.size()) return;
        stage = Stage.DONE;
        onServer(p -> MC.execute(() -> {
            LOG.info("apoc-ark sniper_nest scenes done");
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
