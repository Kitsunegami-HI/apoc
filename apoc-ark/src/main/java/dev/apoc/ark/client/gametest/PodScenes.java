package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.LandingPodBlock;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the landing pods in the placeholder hull's pod bay, to check the
 * two-block pod, its base and its selection outline by eye. Runs when the client starts with {@code -Dapoc.ark.scenes}
 * set ({@code ./gradlew :apoc-ark:runClient -ParkScenes}). It creates a superflat world (the ark dimension and the hull
 * come with the mod), brings the player aboard to the pod bay, plays each scene, saves
 * {@code screenshots/apoc-ark-<scene>.png} in the run directory, and quits.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class PodScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.ark.scenes") != null;
    /** Frames to let a scene settle before the picture. */
    private static final int SETTLE_FRAMES = 30;
    private static final int WARM_UP_TICKS = 60;
    private static final int REDRAW_AFTER_TICKS = 20;
    private static final int SCENE_TICKS = 10;

    /**
     * A scene: where the camera stands and what it looks at, relative to the middle pod's lower half, and whether the
     * hand, hotbar, crosshair and block outline show.
     */
    private record Scene(String name, Vec3 eye, Vec3 target, boolean gui) {}

    private enum Stage { TITLE, LOADING, BOARDING, WARMING, SCENES, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();
    /** The middle pod's lower half, found once the player is aboard. */
    private static BlockPos pod;

    static {
        // The room's south end, looking north at the three pods.
        SCENES.add(new Scene("pod_bay", new Vec3(0.5, 1.6, 5.9), new Vec3(0.5, 1.2, 0.5), false));
        // Close, from the gap beside the next pod: the capsule's two halves and the base.
        SCENES.add(new Scene("pod_close", new Vec3(2.2, 1.7, 3.6), new Vec3(0.5, 1.0, 0.5), false));
        // The outline of each half, as a player sees it when about to use the pod.
        SCENES.add(new Scene("pod_outline_upper", new Vec3(0.5, 0.9, 3.2), new Vec3(0.5, 1.4, 0.5), true));
        SCENES.add(new Scene("pod_outline_lower", new Vec3(0.5, 0.9, 3.2), new Vec3(0.5, 0.45, 0.5), true));
    }

    private PodScenes() {}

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
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> board(server));
                    stage = Stage.BOARDING;
                    ticks = 0;
                }
            }
            case BOARDING -> {
                if (++ticks >= REDRAW_AFTER_TICKS && arrived(mc)) {
                    mc.levelRenderer.allChanged();
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                if (++ticks >= WARM_UP_TICKS) {
                    stage = Stage.SCENES;
                    next();
                }
            }
            case SCENES -> sceneTicks++;
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENE_TICKS) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-ark-" + SCENES.get(index).name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> LOG.info("apoc-ark scene {}: {}", name, message.getString()));
        next();
    }

    private static void next() {
        frames = 0;
        sceneTicks = 0;
        index++;
        Minecraft mc = Minecraft.getInstance();
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-ark scenes done: {} pictures in {}", SCENES.size(), mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Scene scene = SCENES.get(index);
        LOG.info("apoc-ark scene {}", scene.name());
        mc.options.hideGui = !scene.gui();
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel ark = ArkDimension.level(server);
            Vec3 eye = Vec3.atLowerCornerOf(pod).add(scene.eye());
            Vec3 target = Vec3.atLowerCornerOf(pod).add(scene.target());
            Vec3 d = target.subtract(eye);
            float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
            float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.teleportTo(ark, eye.x, eye.y - p.getEyeHeight(), eye.z, yaw, pitch);
            }
        });
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-ark-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** Noon, clear sky; the player aboard in the pod bay, the middle pod noted. */
    private static void board(MinecraftServer server) {
        ServerLevel ark = ArkDimension.level(server);
        ArkState state = ArkState.get(server);
        ArkState.Spot bay = state.spot(ArkPoint.POD_BAY).orElseThrow(() -> new IllegalStateException("no pod bay: is the hull placed?"));
        ark.setDayTime(6000);
        server.overworld().setDayTime(6000);
        server.overworld().setWeatherParameters(6000, 0, false, false);
        List<BlockPos> pods = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(bay.pos().offset(-5, -1, -5), bay.pos().offset(5, 3, 5))) {
            BlockState s = ark.getBlockState(p);
            if (s.is(ArkBlocks.LANDING_POD.get()) && s.getValue(LandingPodBlock.HALF) == DoubleBlockHalf.LOWER) pods.add(p.immutable());
        }
        if (pods.size() != 3) throw new IllegalStateException("the pod bay has " + pods.size() + " pods, not 3");
        pod = pods.get(1);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) ArkTravel.bringAboard(p, bay, ApocArk.id("scenes"));
    }

    private static boolean arrived(Minecraft mc) {
        return pod != null && mc.level != null && mc.level.dimension().equals(ArkDimension.key())
                && mc.level.getBlockState(pod.above()).is(ArkBlocks.LANDING_POD.get());
    }
}
