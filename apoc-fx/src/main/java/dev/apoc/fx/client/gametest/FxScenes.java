package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFocus;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.FxClock;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
 * Development only (not in the jar): photographs each effect on a fixed frame, so a change to a pass can be checked by
 * eye, with and without a shader pack. Runs when the client starts with {@code -Dapoc.fx.scenes} set
 * ({@code ./gradlew :apoc-fx:runClient -PfxScenes}): it creates a superflat world, builds a row of coloured pillars at
 * 4, 12 and 30 blocks, plays each scene with the effect clock held, saves {@code screenshots/apoc-fx-<scene>.png} in the
 * run directory, and quits.
 */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class FxScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.fx.scenes") != null;
    /** Frames to let a scene settle (and a shader pack catch up) before the picture is taken. */
    private static final int SETTLE_FRAMES = 30;
    /** Ticks for the world's chunks to load and draw before the first scene. */
    private static final int WARM_UP_TICKS = 100;
    /**
     * Ticks after joining before the scene is redrawn. Iris rebuilds its pipeline when the world opens, and Sodium
     * restarts its chunk builder with it; a block that changes during that second can be missing from the drawn
     * chunks, so the runner waits for the pillars to reach the client and then has every chunk rebuilt.
     */
    private static final int REDRAW_AFTER_TICKS = 40;

    private static final BlockPos EYE_BLOCK = new BlockPos(0, -60, 0);
    private static final Vec3 NEAR = new Vec3(-2.5, -58, 4.5), MIDDLE = new Vec3(0.5, -58, 12.5), FAR = new Vec3(3.5, -58, 30.5);

    private record Scene(String name, Runnable start) {}

    private enum Stage { TITLE, LOADING, BUILDING, WARMING, SCENES, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        SCENES.add(new Scene("baseline", () -> {}));
        SCENES.add(new Scene("blur", () -> hold(10, () -> FxClient.blur(ScreenBlur.of(0.6f, 4, 100, 4)))));
        SCENES.add(new Scene("focus_near", () -> hold(10, () -> FxClient.focus(ScreenFocus.on(CameraPoint.world(NEAR), 1.5f, 1, 4, 100, 4)))));
        SCENES.add(new Scene("focus_far", () -> hold(10, () -> FxClient.focus(ScreenFocus.on(CameraPoint.world(FAR), 3, 1, 4, 100, 4)))));
        SCENES.add(new Scene("shot_cinema", () -> hold(30, () -> FxClient.play(CameraShot.of(
                CameraPoint.world(new Vec3(-6, -55, 6)), CameraPoint.world(MIDDLE)).timing(20, 200, 20).letterbox().cinema()))));
        SCENES.add(new Scene("cover_half", () -> hold(10, () -> FxClient.cover(ScreenCover.white(20, 10, 20)))));
    }

    private FxScenes() {}

    /** Starts an effect now and holds the clock {@code age} ticks into it. */
    private static void hold(float age, Runnable start) {
        FxClock.hold(null);
        long t = FxClock.tick();
        start.run();
        FxClock.hold(t + age);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
                    // First start in a fresh run directory: skip the accessibility onboarding.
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
                    // No tutorial hints: they are toasts, which no GUI layer or cover reaches.
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> buildScene(server));
                    stage = Stage.BUILDING;
                    ticks = 0;
                }
            }
            case BUILDING -> {
                if (++ticks >= REDRAW_AFTER_TICKS && sceneArrived(mc)) {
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
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        if (++frames < SETTLE_FRAMES) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-fx-" + SCENES.get(index).name() + ".png";
        Consumer<net.minecraft.network.chat.Component> done = message -> LOG.info("apoc-fx scene {}: {}", name, message.getString());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), done);
        next();
    }

    private static void next() {
        FxClient.reset();
        FxClock.hold(null);
        frames = 0;
        index++;
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-fx scenes done: {} pictures in {}", SCENES.size(), Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"));
            Minecraft.getInstance().stop();
            return;
        }
        LOG.info("apoc-fx scene {}", SCENES.get(index).name());
        SCENES.get(index).start().run();
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-fx-scenes", "");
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

    /** Noon, clear sky; the player at the origin facing south down a row of pillars. */
    private static void buildScene(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        pillar(level, NEAR, Blocks.RED_CONCRETE);
        pillar(level, MIDDLE, Blocks.LIME_CONCRETE);
        pillar(level, FAR, Blocks.BLUE_CONCRETE);
        for (int x = -12; x <= 12; x++) {
            for (int y = -60; y < -50; y++) level.setBlockAndUpdate(new BlockPos(x, y, 48), Blocks.WHITE_CONCRETE.defaultBlockState());
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.teleportTo(level, EYE_BLOCK.getX() + 0.5, EYE_BLOCK.getY(), EYE_BLOCK.getZ() + 0.5, 0, 0);
        }
    }

    private static void pillar(ServerLevel level, Vec3 at, Block block) {
        BlockPos base = BlockPos.containing(at.x, -60, at.z);
        for (int y = 0; y < 5; y++) level.setBlockAndUpdate(base.above(y), block.defaultBlockState());
    }

    /** Whether the client's copy of the world has the top of every pillar and the wall's far corner. */
    private static boolean sceneArrived(Minecraft mc) {
        return mc.level != null
                && top(mc, NEAR).is(Blocks.RED_CONCRETE)
                && top(mc, MIDDLE).is(Blocks.LIME_CONCRETE)
                && top(mc, FAR).is(Blocks.BLUE_CONCRETE)
                && mc.level.getBlockState(new BlockPos(12, -51, 48)).is(Blocks.WHITE_CONCRETE);
    }

    private static net.minecraft.world.level.block.state.BlockState top(Minecraft mc, Vec3 at) {
        return mc.level.getBlockState(BlockPos.containing(at.x, -56, at.z));
    }
}
