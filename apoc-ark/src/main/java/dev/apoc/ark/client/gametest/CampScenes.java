package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.camp.Camps;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.PickupQuery;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the camp under the ark ({@code ./gradlew :apoc-ark:runClient -ParkScenes=camp}), in
 * a default world (seed 1): the one that comes by itself, and others on the sea, on a hillside and in the forest. With
 * the jars of apoc-raid and apoc-trade in {@code apoc-ark/run/mods} it has its beacon and its merchants. Pictures go to
 * {@code screenshots/apoc-ark-camp_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class CampScenes {
    static final String MODE = "camp";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final int SETTLE_TICKS = 120;
    private static final Minecraft MC = Minecraft.getInstance();

    /** A picture of the camp {@code dx, dz} from the anchor, taken from {@code eye} towards {@code target}, both from the middle of its floor. */
    private record Shot(String name, int dx, int dz, Vec3 eye, Vec3 target, boolean ferry) {}

    private static final Vec3 OVER = new Vec3(14, 16, 30), FLOOR = new Vec3(0, 0, 2);
    private static final List<Shot> SHOTS = List.of(
            new Shot("anchor", 0, 0, OVER, FLOOR, false),
            new Shot("anchor_back", 0, 0, new Vec3(-16, 14, -28), FLOOR, false),
            new Shot("merchants", 0, 0, new Vec3(0, 2.4, 0), new Vec3(0, 1.8, -8), false),
            new Shot("inside", 0, 0, new Vec3(-5, 2.6, -5), new Vec3(6, 1, 6), false),
            new Shot("ferry", 0, 0, new Vec3(9, 5, 14), new Vec3(0, 2, 0), true),
            new Shot("sea", -150, 20, OVER, FLOOR, false),
            new Shot("hill", 45, -35, OVER, FLOOR, false),
            new Shot("forest", 150, 120, OVER, FLOOR, false));

    private enum Stage { TITLE, LOADING, PREPARING, SHOTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index;
    private static boolean asked;
    private static volatile BlockPos anchor, middle;

    private CampScenes() {}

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
                    MC.getWindow().setWindowed(1280, 800);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-camp", true);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                onServer(p -> {
                    p.server.overworld().setDayTime(2000);
                    p.server.overworld().setWeatherParameters(6000, 0, false, false);
                    BlockPos at = p.server.overworld().getSharedSpawnPos();
                    p.teleportTo(p.server.overworld(), at.getX(), at.getY() + 20, at.getZ(), Set.of(), 0, 60);
                });
                stage = Stage.PREPARING;
            }
            case PREPARING -> {
                onServer(p -> LandingArea.current(p.server).filter(a -> LandingPregen.done(p.server, a) && !Camps.coming(a.centerX(), a.centerZ()))
                        .ifPresent(a -> anchor = new BlockPos(a.centerX(), 0, a.centerZ())));
                fly();
                if (anchor != null) stage = Stage.SHOTS;
            }
            case SHOTS -> shot(SHOTS.get(index));
            default -> {}
        }
    }

    private static void shot(Shot shot) {
        int x = anchor.getX() + shot.dx(), z = anchor.getZ() + shot.dz();
        if (!asked) {
            asked = true;
            middle = null;
            ticks = 0;
            onServer(p -> {
                ServerLevel level = p.server.overworld();
                p.teleportTo(level, x, 110, z + 30, Set.of(), 180, 30);
                boolean first = SHOTS.stream().filter(s -> s.dx() == shot.dx() && s.dz() == shot.dz()).findFirst().orElseThrow() == shot;
                if (first && (shot.dx() != 0 || shot.dz() != 0)) Camps.place(level, ArkConfig.ship().campTemplate().orElseThrow(), x, z);
            });
            return;
        }
        fly();
        if (middle == null) {
            onServer(p -> {
                if (Camps.coming(x, z)) return;
                ServerLevel level = p.server.overworld();
                BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
                if (shot.ferry()) NeoForge.EVENT_BUS.post(new PickupEvent.Called(level, new PickupQuery.Pad(at, 3), p, 0, 4000));
                middle = at;
            });
            return;
        }
        look(shot);
        if (++ticks < SETTLE_TICKS) return;
        LOG.info("apoc-ark camp {}: its floor is at {}, {}", shot.name(), middle, MC.level.getBlockState(middle));
        Screenshot.grab(MC.gameDirectory, "apoc-ark-camp_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> {});
        asked = false;
        if (++index < SHOTS.size()) return;
        stage = Stage.DONE;
        onServer(p -> MC.execute(() -> {
            LOG.info("apoc-ark camp scenes done");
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

    private static void look(Shot shot) {
        Vec3 floor = Vec3.atBottomCenterOf(middle.above()), eye = floor.add(shot.eye()), to = floor.add(shot.target()).subtract(eye);
        MC.player.setPos(eye.x, eye.y - MC.player.getEyeHeight(), eye.z);
        MC.player.setYRot((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90);
        MC.player.setXRot((float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
    }
}
