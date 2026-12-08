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
import dev.apoc.fx.client.ScreenState;
import dev.apoc.fx.client.Timed;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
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

    /** A cover that is full while the player is moved to the Nether, then fades out there. */
    private static final ScreenCover CROSSING = ScreenCover.white(10, 60, 30);
    /** The tick of the cover scene the player is moved on: once the cover is full. */
    private static final int CROSS_AT = 12;
    private static final BlockPos NETHER_ROOM = new BlockPos(0, 100, 0);

    /**
     * A scene: what starts it, how many game ticks to let pass (as well as the settle frames) before the picture, and
     * what to do on each of those ticks.
     */
    private record Scene(String name, Runnable start, int waitTicks, IntConsumer onTick) {
        Scene(String name, Runnable start) {
            this(name, start, 0, t -> {});
        }
    }

    private enum Stage { TITLE, LOADING, BUILDING, WARMING, SCENES, QUITTING, DONE }

    /**
     * Ticks between the last picture and quitting, back in the overworld. Quitting while the Nether's chunks are still
     * being made leaves the integrated server spinning in its shutdown forever: it keeps putting off unloading a chunk
     * whose generation has not finished.
     */
    private static final int QUIT_AFTER_TICKS = 200;

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    /** The faintest the cover got while the dimension changed, and whether the loading screen came up. */
    private static float crossingLow = 1;
    private static boolean crossingLoadingSeen;
    private static int crossedAt = -1;
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        SCENES.add(new Scene("baseline", () -> {}));
        SCENES.add(new Scene("blur", () -> hold(10, () -> FxClient.blur(ScreenBlur.of(0.6f, 4, 100, 4)))));
        SCENES.add(new Scene("focus_near", () -> hold(10, () -> FxClient.focus(ScreenFocus.on(CameraPoint.world(NEAR), 1.5f, 1, 4, 100, 4)))));
        SCENES.add(new Scene("focus_far", () -> hold(10, () -> FxClient.focus(ScreenFocus.on(CameraPoint.world(FAR), 3, 1, 4, 100, 4)))));
        SCENES.add(new Scene("shot_cinema", () -> hold(30, () -> FxClient.play(CameraShot.of(
                CameraPoint.world(new Vec3(-6, -55, 6)), CameraPoint.world(MIDDLE)).timing(20, 200, 20).letterbox().cinema()))));
        SCENES.add(new Scene("cover_half", () -> hold(10, () -> FxClient.cover(ScreenCover.white(20, 10, 20)))));
        // In real time: the server moves the player to the Nether while the cover is full; the picture is taken halfway
        // through the fade-out on the far side. Keep it last: it leaves the player in the Nether.
        SCENES.add(new Scene("cover_dimension", () -> FxClient.cover(CROSSING),
                CROSSING.timing().fullUntil() + CROSSING.timing().out() / 2, FxScenes::crossing));
    }

    /** Each tick of the cover scene: moves the player once the cover is full. */
    private static void crossing(int t) {
        Minecraft mc = Minecraft.getInstance();
        if (t == CROSS_AT && mc.getSingleplayerServer() != null) {
            MinecraftServer server = mc.getSingleplayerServer();
            server.execute(() -> toNether(server));
        }
    }

    /**
     * A lit pocket in the Nether's rock, made while the scene world is built: making the Nether's chunks on the move
     * itself can hold the server up past the end of the cover.
     */
    private static void netherRoom(MinecraftServer server) {
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) return;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                nether.setBlockAndUpdate(NETHER_ROOM.offset(x, -1, z), Blocks.GLOWSTONE.defaultBlockState());
                for (int y = 0; y < 4; y++) nether.setBlockAndUpdate(NETHER_ROOM.offset(x, y, z), Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static void toNether(MinecraftServer server) {
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.teleportTo(nether, NETHER_ROOM.getX() + 0.5, NETHER_ROOM.getY(), NETHER_ROOM.getZ() + 0.5, 0, 0);
        }
    }

    /** Back to where the scenes started, before quitting. */
    private static void backHome(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != server.overworld()) {
                p.teleportTo(server.overworld(), EYE_BLOCK.getX() + 0.5, EYE_BLOCK.getY(), EYE_BLOCK.getZ() + 0.5, 0, 0);
            }
        }
    }

    /**
     * While the cover scene runs: notes the tick the client reaches the Nether, and how faint the cover got between the
     * move and the start of its fade-out (it must stay full).
     */
    private static void watchCrossing(Minecraft mc) {
        if (!"cover_dimension".equals(SCENES.get(index).name())) return;
        if (crossedAt < 0 && mc.level != null && mc.level.dimension() == Level.NETHER) crossedAt = sceneTicks;
        if (sceneTicks < CROSS_AT || sceneTicks >= CROSSING.timing().fullUntil()) return;
        Timed<ScreenCover> cover = ScreenState.cover();
        float w = cover == null ? 0 : cover.weight();
        if (w < 1) {
            LOG.warn("apoc-fx scene cover_dimension: cover at {} on scene tick {} (clock {}, cover age {}, screen {})", w, sceneTicks,
                    FxClock.now(), cover == null ? "none" : cover.age(), mc.screen == null ? "none" : mc.screen.getClass().getSimpleName());
        }
        crossingLow = Math.min(crossingLow, w);
        if (mc.screen instanceof ReceivingLevelScreen) crossingLoadingSeen = true;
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
                    // Another window taking the focus would open the pause menu and stop the effect clock mid-scene.
                    mc.options.pauseOnLostFocus = false;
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
            case SCENES -> SCENES.get(index).onTick().accept(++sceneTicks);
            case QUITTING -> {
                if (++ticks == 1 && mc.getSingleplayerServer() != null) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> backHome(server));
                }
                if (ticks >= QUIT_AFTER_TICKS) {
                    stage = Stage.DONE;
                    mc.stop();
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        Minecraft mc = Minecraft.getInstance();
        watchCrossing(mc);
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENES.get(index).waitTicks()) return;
        if ("cover_dimension".equals(SCENES.get(index).name())) {
            LOG.info("apoc-fx scene cover_dimension: moved on scene tick {}, reached the Nether on tick {}, fade-out from tick {}; now in {}; between the move and the fade-out the cover stayed at {} or more (loading screen {})",
                    CROSS_AT, crossedAt, CROSSING.timing().fullUntil(), mc.level == null ? "no level" : mc.level.dimension().location(), crossingLow, crossingLoadingSeen ? "seen" : "not seen");
        }
        String name = "apoc-fx-" + SCENES.get(index).name() + ".png";
        Consumer<net.minecraft.network.chat.Component> done = message -> LOG.info("apoc-fx scene {}: {}", name, message.getString());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), done);
        next();
    }

    private static void next() {
        FxClient.reset();
        FxClock.hold(null);
        frames = 0;
        sceneTicks = 0;
        index++;
        if (index >= SCENES.size()) {
            stage = Stage.QUITTING;
            ticks = 0;
            LOG.info("apoc-fx scenes done: {} pictures in {}", SCENES.size(), Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"));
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
        rules.getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false, null);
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
        netherRoom(server);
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
