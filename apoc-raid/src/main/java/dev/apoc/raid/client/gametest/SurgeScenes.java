package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.client.SurgeSky;
import dev.apoc.raid.surge.SurgeRules;
import dev.apoc.raid.surge.SurgeSync;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the surge's fog and sky on a fixed frame, to check them by eye with and
 * without a shader pack. Runs when the client starts with {@code -Dapoc.raid.scenes} set to anything but {@code summary} and {@code ash_storm}
 * ({@code ./gradlew :apoc-raid:runClient -PraidScenes}, and {@code -PfxSeed=<dir>} for Sodium and Iris as in the
 * README). It creates a superflat world at noon, puts up coloured pillars 8 to 64 blocks ahead and a wall at 96, plays
 * each scene, saves {@code screenshots/apoc-raid-surge-<scene>.png} in the run directory, logs how thick the fog is drawn
 * each tick of a stop, and quits. Half-way states are handed to the client directly; the waves and the stop go through
 * the server's command and the real payload.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SurgeScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.raid.scenes") != null
            && !List.of("summary", "ash_storm").contains(System.getProperty("apoc.raid.scenes"));
    /** Frames to let a scene settle (and a shader pack catch up) before the picture. */
    private static final int SETTLE_FRAMES = 30;
    private static final int WARM_UP_TICKS = 100;
    private static final int REDRAW_AFTER_TICKS = 40;
    /** Long enough for the drawn fog to reach any target (it moves 1/FADE_TICKS a tick). */
    private static final int FADE_WAIT = SurgeSync.FADE_TICKS + 20;
    private static final int[] PILLARS = {8, 16, 24, 32, 48, 64};
    private static final Block[] COLOURS = {Blocks.RED_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.LIME_CONCRETE,
            Blocks.LIGHT_BLUE_CONCRETE, Blocks.MAGENTA_CONCRETE};
    private static final int WALL_Z = 96;

    /** A scene: what starts it, and how many ticks to let pass before the picture (as well as the settle frames). */
    private record Scene(String name, Runnable start, int waitTicks) {}

    private enum Stage { TITLE, LOADING, BUILDING, WARMING, SCENES, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();
    /** The drawn thickness each tick of the stop scene, logged when it ends. */
    private static final List<String> STOP_TRACE = new ArrayList<>();

    static {
        SCENES.add(new Scene("calm", () -> {}, 0));
        SCENES.add(new Scene("warning_half", () -> receive(SurgePhase.WARNING, 3000, 6000), FADE_WAIT));
        SCENES.add(new Scene("wave", () -> command("apoc_raid surge start", "apoc_raid surge next"), FADE_WAIT));
        // Three ticks after the server says calm: still nearly full, not cleared in a frame.
        SCENES.add(new Scene("stop_after_3_ticks", () -> command("apoc_raid surge stop"), 3));
        SCENES.add(new Scene("stop_settled", () -> {}, FADE_WAIT));
        SCENES.add(new Scene("aftermath_half", () -> receive(SurgePhase.AFTERMATH, SurgeSync.CLEAR_TICKS / 2, 15 * SurgeRules.TICKS_PER_MINUTE),
                FADE_WAIT));
    }

    private SurgeScenes() {}

    /** Hands the client a state as if the server had sent it. */
    private static void receive(SurgePhase phase, long elapsed, long length) {
        SurgeSky.receive(new SurgeSync(phase, elapsed, length, List.of(ResourceLocation.withDefaultNamespace("overworld"))));
    }

    private static void command(String... commands) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            for (String c : commands) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c);
        });
    }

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
                    mc.options.hideGui = true;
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
            case SCENES -> {
                sceneTicks++;
                if (SCENES.get(index).name().startsWith("stop")) {
                    STOP_TRACE.add(String.format(Locale.ROOT, "%.3f", SurgeSky.intensity(1)));
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        if (++frames < SETTLE_FRAMES && SCENES.get(index).waitTicks() > 3 || sceneTicks < SCENES.get(index).waitTicks()) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-raid-surge-" + SCENES.get(index).name() + ".png";
        float drawn = SurgeSky.intensity(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(),
                message -> LOG.info("apoc-raid scene {} (fog drawn at {}): {}", name, String.format(Locale.ROOT, "%.3f", drawn), message.getString()));
        next();
    }

    private static void next() {
        frames = 0;
        sceneTicks = 0;
        index++;
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-raid stop, fog drawn each tick: {}", STOP_TRACE);
            LOG.info("apoc-raid scenes done: {} pictures in {}", SCENES.size(), Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"));
            Minecraft.getInstance().stop();
            return;
        }
        LOG.info("apoc-raid scene {}", SCENES.get(index).name());
        SCENES.get(index).start().run();
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-raid-scenes", "");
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

    /** Noon, clear sky; the player at the origin facing south down a row of pillars, a white wall at the end. */
    private static void buildScene(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        for (int i = 0; i < PILLARS.length; i++) {
            BlockPos base = new BlockPos(i % 2 == 0 ? -3 : 3, -60, PILLARS[i]);
            for (int y = 0; y < 6; y++) level.setBlockAndUpdate(base.above(y), COLOURS[i].defaultBlockState());
        }
        for (int x = -24; x <= 24; x++) {
            for (int y = -60; y < -44; y++) level.setBlockAndUpdate(new BlockPos(x, y, WALL_Z), Blocks.WHITE_CONCRETE.defaultBlockState());
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) p.teleportTo(level, 0.5, -60, 0.5, 0, 0);
    }

    private static boolean sceneArrived(Minecraft mc) {
        if (mc.level == null) return false;
        for (int i = 0; i < PILLARS.length; i++) {
            if (!mc.level.getBlockState(new BlockPos(i % 2 == 0 ? -3 : 3, -55, PILLARS[i])).is(COLOURS[i])) return false;
        }
        return mc.level.getBlockState(new BlockPos(24, -45, WALL_Z)).is(Blocks.WHITE_CONCRETE);
    }
}
