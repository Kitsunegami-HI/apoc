package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.LandingPodBlock;
import dev.apoc.ark.client.PodScreen;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.landing.PodScreens;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.map.client.TerrainMapWidget;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): pictures to check by eye. Runs when the client starts with {@code -Dapoc.ark.scenes}
 * set, creates a world, brings the player aboard to the placeholder hull's pod bay, saves
 * {@code screenshots/apoc-ark-<scene>.png} in the run directory, and quits.
 *
 * <ul>
 *   <li>{@code pods} ({@code ./gradlew :apoc-ark:runClient -ParkScenes}): a superflat world; the two-block pods, their
 *   bases and selection outlines in the pod bay.</li>
 *   <li>{@code landing} ({@code -ParkScenes=landing}): a default world (seed 1, so runs compare); the pod screen while
 *   the landing area is pre-generated, and once it is ready: with no drop pod, with three, and with a point picked.
 *   Logs how long the preparation took and the server's average tick meanwhile; {@code -ParkPregen=<chunks a tick>}
 *   tries another budget.</li>
 * </ul>
 * {@code sights} is {@link SightScenes}, {@code warehouse} {@link WarehouseScenes}, {@code safehouse}
 * {@link SafehouseScenes}, {@code ferry} {@link FerryScenes}, {@code camp}
 * {@link CampScenes}, {@code chart} {@link ChartScenes}, {@code cabins} {@link CabinScenes}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class PodScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String MODE = System.getProperty("apoc.ark.scenes");
    private static final boolean ENABLED = MODE != null && !MODE.equals(SightScenes.MODE) && !MODE.equals(WarehouseScenes.MODE)
            && !MODE.equals(SafehouseScenes.MODE) && !MODE.equals(FerryScenes.MODE) && !MODE.equals(CampScenes.MODE)
            && !MODE.equals(TripScenes.HOST) && !MODE.equals(TripScenes.GUEST) && !MODE.startsWith(TakeOffScenes.SQUAD) && !MODE.startsWith(VoyageScenes.SQUAD)
            && !MODE.equals(JumpScenes.MODE) && !MODE.equals(ChartScenes.MODE) && !MODE.equals(BatteryScenes.MODE) && !MODE.equals(ScopeScenes.MODE) && !MODE.equals(ScopeScenes.SALVO) && !MODE.equals(ChartScenes.BRIDGE) && !MODE.equals(CabinScenes.MODE) && !MODE.equals(CabinScenes.SUITE) && !CabinScenes.FACTORY && !CabinScenes.BATHS && !CabinScenes.HOMES && !MODE.equals(RaidScenes.MODE) && !MODE.equals(RepairScenes.MODE)
            && !MODE.equals(StyleScenes.MODE) && !MODE.equals(StallScenes.MODE)
            && !MODE.equals(SniperNestScenes.MODE) && !MODE.equals(MovingScenes.MODE) && !MODE.equals(AboardScenes.MODE) && !MODE.startsWith(DeckScenes.MODE);
    private static final boolean LANDING = "landing".equals(MODE);
    /** Frames to let a scene settle before the picture. */
    private static final int SETTLE_FRAMES = 30;
    private static final int WARM_UP_TICKS = 60;
    private static final int REDRAW_AFTER_TICKS = 20;
    private static final int SCENE_TICKS = 10;
    /** Ticks for the map to fetch its tiles before the picture. */
    private static final int MAP_TICKS = 80;
    /** How far the preparation must have got for the "surveying" picture. */
    private static final int SURVEYING_SHOT_AT = 30;

    /**
     * A scene: where the camera stands and what it looks at, relative to the middle pod's lower half, and whether the
     * hand, hotbar, crosshair and block outline show.
     */
    private record Scene(String name, Vec3 eye, Vec3 target, boolean gui) {}

    private enum Stage { TITLE, LOADING, BOARDING, WARMING, SCENES, LANDING, DONE }

    /** The landing scenes, in order. */
    private enum Shot { SURVEYING, NO_DROP_POD, READY, PICKED, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();
    /** The middle pod's lower half, found once the player is aboard. */
    private static BlockPos pod;

    private static Shot shot = Shot.SURVEYING;
    /** Ticks since the pod screen was asked for; -1 when it is not. */
    private static int screenTicks = -1;
    private static volatile @Nullable LandingPregen.Progress progress;
    private static long tickNanosSum, tickNanosMax, tickSamples, pausedSamples;
    /** The server's average tick once the area is ready, for comparison. */
    private static long idleNanosSum, idleSamples;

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
                    if (LANDING) {
                        Integer budget = Integer.getInteger("apoc.ark.scenes.pregen");
                        if (budget != null) ArkConfig.overridePregen(new ArkConfig.Pregen(budget, ArkConfig.Pregen.DEFAULT.pauseAboveMspt()));
                        mc.getWindow().setWindowed(1280, 960);
                        mc.options.guiScale().set(2);
                        mc.resizeDisplay();
                    }
                    createWorld(mc, LANDING ? "apoc-ark-landing" : "apoc-ark-scenes", LANDING);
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
                    if (LANDING) {
                        stage = Stage.LANDING;
                        mc.options.hideGui = false;
                    } else {
                        stage = Stage.SCENES;
                        next();
                    }
                }
            }
            case SCENES -> sceneTicks++;
            case LANDING -> landingTick(mc);
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENE_TICKS) return;
        Minecraft mc = Minecraft.getInstance();
        grab(mc, SCENES.get(index).name());
        next();
    }

    private static void grab(Minecraft mc, String scene) {
        String name = "apoc-ark-" + scene + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> LOG.info("apoc-ark scene {}: {}", name, message.getString()));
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

    /**
     * The landing scenes: the pod screen once the preparation is under way, again once it is ready, and with a point
     * picked; meanwhile the server's average tick is sampled while chunks are generated.
     */
    private static void landingTick(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> progress = LandingPregen.progress().orElse(null));
        LandingPregen.Progress p = progress;
        if (p != null && p.phase() == LandingPregen.Phase.GENERATING) {
            long nanos = server.getAverageTickTimeNanos();
            tickNanosSum += nanos;
            tickNanosMax = Math.max(tickNanosMax, nanos);
            tickSamples++;
            if (p.paused()) pausedSamples++;
        } else if (p != null && p.phase() == LandingPregen.Phase.READY && shot == Shot.READY && screenTicks >= MAP_TICKS) {
            // The average covers the last 100 ticks: by now none of them generated anything.
            idleNanosSum += server.getAverageTickTimeNanos();
            idleSamples++;
        }
        if (screenTicks >= 0) screenTicks++;
        switch (shot) {
            case SURVEYING -> {
                if (p == null) return;
                if (p.phase() == LandingPregen.Phase.READY) {
                    LOG.info("apoc-ark scene pod_screen_surveying skipped: the landing area was ready before the picture");
                    shot = Shot.NO_DROP_POD;
                } else if (screenTicks < 0 && p.phase() == LandingPregen.Phase.GENERATING && p.percent() >= SURVEYING_SHOT_AT) {
                    openPodScreen(server);
                } else if (screenTicks >= MAP_TICKS && mc.screen instanceof PodScreen) {
                    grab(mc, "pod_screen_surveying");
                    mc.setScreen(null);
                    screenTicks = -1;
                    shot = Shot.NO_DROP_POD;
                }
            }
            case NO_DROP_POD -> {
                if (screenTicks < 0) {
                    if (p != null && p.phase() == LandingPregen.Phase.READY) openPodScreen(server);
                } else if (screenTicks >= MAP_TICKS * 2 && mc.screen instanceof PodScreen) {
                    grab(mc, "pod_screen_no_drop_pod");
                    mc.setScreen(null);
                    screenTicks = -1;
                    shot = Shot.READY;
                    server.execute(() -> {
                        for (ServerPlayer player : server.getPlayerList().getPlayers()) player.getInventory().add(new ItemStack(ArkItems.DROP_POD.get(), 3));
                    });
                }
            }
            case READY -> {
                if (screenTicks < 0) {
                    if (p != null && p.phase() == LandingPregen.Phase.READY) {
                        logTiming(p);
                        openPodScreen(server);
                    }
                } else if (screenTicks >= MAP_TICKS * 2 && mc.screen instanceof PodScreen) {
                    LOG.info("apoc-ark landing scenes: the server's average tick once the area was ready: {} ms",
                            String.format("%.1f", idleSamples == 0 ? 0 : idleNanosSum / (double) idleSamples / 1e6));
                    grab(mc, "pod_screen_ready");
                    screenTicks = 0;
                    shot = Shot.PICKED;
                    // A point north-east of the anchor, as a player's click picks it.
                    TerrainMapWidget map = mc.screen.children().stream().filter(TerrainMapWidget.class::isInstance).map(TerrainMapWidget.class::cast).findFirst().orElseThrow();
                    double x = map.getX() + map.getWidth() * 0.6, y = map.getY() + map.getHeight() * 0.42;
                    mc.screen.mouseClicked(x, y, 0);
                    mc.screen.mouseReleased(x, y, 0);
                }
            }
            case PICKED -> {
                if (screenTicks >= SCENE_TICKS) {
                    grab(mc, "pod_screen_picked");
                    shot = Shot.DONE;
                    stage = Stage.DONE;
                    LOG.info("apoc-ark landing scenes done: pictures in {}", mc.gameDirectory.toPath().resolve("screenshots"));
                    mc.stop();
                }
            }
            default -> {}
        }
    }

    private static void openPodScreen(MinecraftServer server) {
        screenTicks = 0;
        server.execute(() -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) PodScreens.open(player, pod);
        });
    }

    private static void logTiming(LandingPregen.Progress p) {
        double meanMs = tickSamples == 0 ? 0 : tickNanosSum / (double) tickSamples / 1e6;
        LOG.info("apoc-ark landing scenes: the landing area ({} chunks: {} generated, {} there before) was ready in {} s at {} chunks a"
                        + " tick; the server's average tick while generating: mean {} ms, highest {} ms; paused {}% of the time",
                p.total(), p.generated(), p.existing(), String.format("%.1f", p.millis() / 1000.0), ArkConfig.pregen().chunksPerTick(),
                String.format("%.1f", meanMs), String.format("%.1f", tickNanosMax / 1e6), tickSamples == 0 ? 0 : pausedSamples * 100 / tickSamples);
    }

    /** Creates and enters a creative, peaceful world where the time and weather stand still: the default kind, or superflat. */
    static void createWorld(Minecraft mc, String folder, boolean normal) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, folder, "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        ResourceKey<WorldPreset> preset = normal ? WorldPresets.NORMAL : WorldPresets.FLAT;
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(Long.getLong("apoc.ark.scenes.seed", 1), normal, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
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
