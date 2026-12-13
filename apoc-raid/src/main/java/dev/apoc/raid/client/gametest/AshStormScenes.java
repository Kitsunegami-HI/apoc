package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.atmosphere.AtmosphereMix;
import dev.apoc.fx.client.atmosphere.AtmosphereClient;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.client.DisasterWindSound;
import dev.apoc.raid.disaster.DisasterKind;
import dev.apoc.raid.disaster.Disasters;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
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
 * Development only (not in the jar): photographs an ash storm (or a cold wave, or acid rain) from its warning to its end, the real one: it is started on
 * the server, its time made to pass, and what the pictures show is what {@code DisasterSky} told the client. Runs with
 * {@code ./gradlew :apoc-raid:runClient -PraidScenes=ash_storm} (and {@code -PfxSeed=<dir>}, README); saves
 * {@code screenshots/apoc-raid-ash-<scene>.png} and quits. The player stands in the middle of a region looking south, where
 * the eye is, the next region over: coloured pillars 8 to 64 blocks ahead, a white wall at 96.
 *
 * <p>One scene runs out over the storm's edge and logs how far each thing drawn moves from one tick to the next at most
 * (the haze, the wind, the way to the eye): none of it may jump.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class AshStormScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String WHICH = String.valueOf(System.getProperty("apoc.raid.scenes"));
    private static final boolean ENABLED = List.of("ash_storm", "cold_wave", "acid_rain").contains(WHICH);
    /** The disaster photographed: the ash storm, or with {@code -PraidScenes=cold_wave} or {@code acid_rain} one of the others. */
    private static final ResourceLocation KIND = switch (WHICH) {
        case "cold_wave" -> Disasters.COLD_WAVE;
        case "acid_rain" -> Disasters.ACID_RAIN;
        default -> Disasters.ASH_STORM;
    };
    private static final int SETTLE_FRAMES = 30, WARM_UP_TICKS = 100, REDRAW_AFTER_TICKS = 40;
    /** A look of the server's, the change easing in, and some. */
    private static final int EASED = 60;
    private static final long MINUTE = DisasterKind.TICKS_PER_MINUTE;
    /** Where the player stands: the middle of region 0, 0. The eye is the next region south. */
    private static final int X = 256, Y = -60, Z = 256;
    private static final int[] PILLARS = {8, 16, 24, 32, 48, 64};
    private static final Block[] COLOURS = {Blocks.RED_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.LIME_CONCRETE,
            Blocks.LIGHT_BLUE_CONCRETE, Blocks.MAGENTA_CONCRETE};
    private static final int WALL = 96;
    /** A hut, dark at the back of it, its doorway to the south. */
    private static final int HUT_X = X + 44, HUT_Z = Z - 12;
    /** The run: out over the storm's east edge (a ring past the eye's region), at a sprint. */
    private static final double EDGE = 1024, RUN_FROM = EDGE - 50, RUN_SPEED = 0.28;
    private static final int RUN_TICKS = 360;

    /** A scene: what starts it on the server, and how many ticks to let pass before the picture. */
    private record Scene(String name, Consumer<MinecraftServer> start, int waitTicks) {}

    private enum Stage { TITLE, LOADING, BUILDING, WARMING, SCENES, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();
    /** The run's drawing, a tick at a time. */
    private static final List<float[]> TRACE = new ArrayList<>();

    static {
        scene("clear", s -> {}, 0);
        scene("warning_half", s -> {
            Disasters.start(s, KIND, s.overworld(), new RegionPos(0, 1));
            Disasters.elapse(s, 3 * MINUTE / 2);
        }, EASED);
        // Short of its end by more than the pictures take: the next scene ends it.
        scene("warning", s -> Disasters.elapse(s, 3 * MINUTE / 2 - 400), EASED);
        // It reaches the player's region two minutes after its eye, and is half way up half a minute later.
        scene("arriving", s -> {
            Disasters.next(s);
            Disasters.elapse(s, 2 * MINUTE + MINUTE / 2);
        }, EASED);
        scene("storm", s -> Disasters.elapse(s, MINUTE), EASED + 20);
        // Into the wind, long enough for the lens to gather its dust.
        scene("upwind", s -> {
            float into = Disasters.current(s).wind() + 180;
            stand(s, X + 0.5, Z + 0.5, into);
        }, 440);
        scene("indoors", s -> stand(s, HUT_X + 0.5, HUT_Z + 1.5, 0), 120);
        scene("night", s -> {
            stand(s, X + 0.5, Z + 0.5, 0);
            s.overworld().setDayTime(18000);
        }, 120);
        // Out over the edge; then looking back at it from outside.
        scene("run", s -> {
            s.overworld().setDayTime(6000);
            stand(s, RUN_FROM, Z + 0.5, 0);
        }, 100 + RUN_TICKS);
        scene("outside", s -> stand(s, EDGE + 100, Z + 0.5, 60), EASED + 40);
        scene("easing", s -> {
            stand(s, X + 0.5, Z + 0.5, 0);
            Disasters.next(s);
            Disasters.elapse(s, 2 * MINUTE);
        }, EASED + 60);
        scene("over", s -> Disasters.elapse(s, 5 * MINUTE), 240);
    }

    private AshStormScenes() {}

    private static void scene(String name, Consumer<MinecraftServer> start, int waitTicks) {
        SCENES.add(new Scene(name, start, waitTicks));
    }

    private static void stand(MinecraftServer server, double x, double z, float yaw) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) p.teleportTo(server.overworld(), x, Y, z, yaw, 0);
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
                if (SCENES.get(index).name().equals("run") && sceneTicks > 100) run(mc);
            }
            default -> {}
        }
    }

    /** One tick of the run over the storm's edge, and what is drawn of it. */
    private static void run(Minecraft mc) {
        if (mc.player == null) return;
        mc.player.setPos(RUN_FROM + (sceneTicks - 100) * RUN_SPEED, Y, Z + 0.5);
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        // The way to the eye as it shows: there is one before there is any haze that way.
        TRACE.add(new float[] {m.density, m.washAmount, m.windX, m.windZ, m.directional * m.bearingX, m.directional * m.bearingZ,
                DisasterWindSound.loudness()});
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        Scene scene = SCENES.get(index);
        if (++frames < SETTLE_FRAMES || sceneTicks < scene.waitTicks()) return;
        Minecraft mc = Minecraft.getInstance();
        AtmosphereMix.Mixed m = AtmosphereClient.mixed();
        String drawn = String.format(Locale.ROOT, "haze %.4f a block, towards the eye %.2f, washed %.2f, wind %.1f, %.1f, heard at %.2f",
                m.density, m.directional, m.washAmount, m.windX, m.windZ, DisasterWindSound.loudness());
        String name = "apoc-raid-" + (KIND.equals(Disasters.ASH_STORM) ? "ash" : KIND.getPath()) + "-" + scene.name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> LOG.info("apoc-raid scene {} ({}): {}", name, drawn, message.getString()));
        next();
    }

    private static void next() {
        frames = 0;
        sceneTicks = 0;
        index++;
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            logTrace();
            LOG.info("apoc-raid scenes done: {} pictures in {}", SCENES.size(), Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"));
            Minecraft.getInstance().stop();
            return;
        }
        Scene scene = SCENES.get(index);
        LOG.info("apoc-raid scene {}", scene.name());
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> scene.start().accept(server));
    }

    /** Where each thing drawn began and ended over the run, and the most it moved from one tick to the next. */
    private static void logTrace() {
        String[] what = {"haze", "washed", "wind x", "wind z", "towards the eye x", "towards the eye z", "heard"};
        for (int k = 0; k < what.length; k++) {
            float most = 0;
            int at = 0;
            for (int t = 1; t < TRACE.size(); t++) {
                float step = Math.abs(TRACE.get(t)[k] - TRACE.get(t - 1)[k]);
                if (step > most) {
                    most = step;
                    at = t;
                }
            }
            if (TRACE.isEmpty()) continue;
            LOG.info("apoc-raid run, {}: from {} to {} over {} ticks, at most {} in one (tick {})", what[k],
                    String.format(Locale.ROOT, "%.4f", TRACE.getFirst()[k]), String.format(Locale.ROOT, "%.4f", TRACE.getLast()[k]), TRACE.size(),
                    String.format(Locale.ROOT, "%.4f", most), at);
        }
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

    /** Noon, clear sky: the pillars and the wall, the hut with pillars before its door, and the player. */
    private static void buildScene(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        for (int i = 0; i < PILLARS.length; i++) {
            pillar(level, X + (i % 2 == 0 ? -3 : 3), Z + PILLARS[i], COLOURS[i]);
            if (i < 3) pillar(level, HUT_X + (i % 2 == 0 ? -1 : 1), Z + PILLARS[i], COLOURS[i]);
        }
        for (int x = X - 24; x <= X + 24; x++) {
            for (int y = Y; y < Y + 16; y++) level.setBlockAndUpdate(new BlockPos(x, y, Z + WALL), Blocks.WHITE_CONCRETE.defaultBlockState());
        }
        for (int x = HUT_X - 3; x <= HUT_X + 3; x++) {
            for (int z = HUT_Z; z <= Z; z++) {
                for (int y = Y; y <= Y + 4; y++) {
                    boolean wall = x == HUT_X - 3 || x == HUT_X + 3 || z == HUT_Z || z == Z || y == Y + 4;
                    boolean door = z == Z && Math.abs(x - HUT_X) <= 1 && y < Y + 3;
                    if (wall && !door) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
        }
        stand(server, X + 0.5, Z + 0.5, 0);
    }

    private static void pillar(ServerLevel level, int x, int z, Block block) {
        for (int y = 0; y < 6; y++) level.setBlockAndUpdate(new BlockPos(x, Y + y, z), block.defaultBlockState());
    }

    private static boolean sceneArrived(Minecraft mc) {
        if (mc.level == null) return false;
        for (int i = 0; i < PILLARS.length; i++) {
            if (!mc.level.getBlockState(new BlockPos(X + (i % 2 == 0 ? -3 : 3), Y + 5, Z + PILLARS[i])).is(COLOURS[i])) return false;
        }
        return mc.level.getBlockState(new BlockPos(X + 24, Y + 15, Z + WALL)).is(Blocks.WHITE_CONCRETE);
    }
}
