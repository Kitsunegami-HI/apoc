package dev.apoc.map.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.map.ApocMap;
import dev.apoc.map.ShardPos;
import dev.apoc.map.SurveyReport;
import dev.apoc.map.TerrainSummary;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.TerrainClient;
import dev.apoc.map.client.TerrainMapWidget;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the map, so a change can be checked by eye, with and without a shader
 * pack. Runs when the client starts with {@code -Dapoc.map.scenes} set ({@code ./gradlew :apoc-map:runClient
 * -PmapScenes}): it creates a normal world from a fixed seed, generates the 32 × 32 chunks of the shard around spawn
 * (as pre-generation would), lets them unload, surveys them and logs how long that took and how big the result is
 * ("apoc-map bench"), then opens a screen with the map and takes each picture
 * ({@code screenshots/apoc-map-<scene>.png} in the run directory). Next, from the ground of that world, the silhouette of
 * a hull built out of sight: behind a ridge, high up, overhead. Then it leaves for a second, empty world (the void
 * preset: sky all round, as around the ark) and photographs the far view ({@code FarTerrain}) there from a few eyes,
 * as from an ark's deck: the surveyed shard laid out 5 × 5 times about {@link #FAR_DROP} blocks below, with real blocks
 * in the scene to see what covers what. It logs how each picture was composited, how many shards and quads were drawn
 * and what that cost each frame (render thread and GPU), and quits.
 */
@EventBusSubscriber(modid = ApocMap.MODID, value = Dist.CLIENT)
public final class MapScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.map.scenes") != null;
    private static final long SEED = 20261208L;
    /** Frames to let a scene settle before the picture is taken. */
    private static final int SETTLE_FRAMES = 20;
    /** Ticks for generated chunks to unload and save, so the survey reads most of them from disk. */
    private static final int UNLOAD_TICKS = 200;
    /** Give up waiting for tiles after this many ticks and photograph what is there. */
    private static final int TILE_TIMEOUT = 400;
    /** Server time per tick spent generating the shard. */
    private static final long GENERATE_NANOS = 40_000_000L;

    private enum Stage { TITLE, LOADING, STARTING, GENERATING, UNLOADING, SURVEYING, SCENES, HULL, LEAVING, VOID_TITLE, VOID_LOADING, WARMING, FAR, DONE }

    private record Scene(String name, Consumer<TerrainMapWidget> setUp) {}

    /**
     * A picture of the far view: where the eye is, which way it looks, the time of day, and in the ground pictures where
     * the silhouette's corner goes.
     */
    private record FarScene(String name, Vec3 eye, float yaw, float pitch, long dayTime, @Nullable Vec3 silhouette) {
        FarScene(String name, Vec3 eye, float yaw, float pitch, long dayTime) {
            this(name, eye, yaw, pitch, dayTime, null);
        }
    }

    /** Render distance for every picture, in chunks: vanilla's terrain fog ends at 192 blocks. */
    private static final int RENDER_DISTANCE = 12;
    /** How much lower the far view lies than the terrain it was surveyed from: about 230 blocks below the eyes. */
    private static final int FAR_DROP = 150;
    /** Shards each way of the surveyed one that repeat it: 5 × 5 copies, 2560 blocks across. */
    private static final int FAR_REPEAT = 2;
    /**
     * Ticks in the void world before the first far picture: Iris rebuilds its pipeline on joining; Distant Horizons
     * needs longer to build its level of detail of the far tower.
     */
    private static final int FAR_WARM_UP = 100, FAR_WARM_UP_DH = 1200;
    /** Frames per far picture: shader packs blend frames over time. The cost is averaged over the last of them. */
    private static final int FAR_SETTLE_FRAMES = 60, FAR_MEASURE_FRAMES = 30;
    /**
     * Real blocks in the void world, to see what covers what (the eye below vanilla's clouds, which lie at 192): a lime
     * deck just below the eye; north of it a red tower 130
     * blocks out (inside the render distance) and, a little east, an orange tower 330 blocks out (beyond it: only Distant
     * Horizons draws it, as a level of detail). The orange tower stands from the world's floor, below the far view's
     * terrain, up past the eye: where the terrain is nearer it covers the tower's foot, above that the tower covers the
     * terrain. Around the tower's foot, a yellow slab 41 blocks across at y -60, which only Distant Horizons draws: it
     * shows where the far view's terrain lies lower (valleys, water) and is hidden under its hills. West of the eye, a
     * wall of light blue glass 4 blocks away.
     */
    private static final BlockPos DECK = new BlockPos(0, 172, 40), TOWER = new BlockPos(0, 130, -90), FAR_TOWER = new BlockPos(60, -64, -290), FAR_SLAB = new BlockPos(60, -60, -290),
            GLASS = new BlockPos(-4, 170, 40);
    private static final Vec3 EYE = new Vec3(0.5, 180, 40.5);
    private static final List<FarScene> FAR_SCENES = List.of(
            // Down past the deck's edge, as from an ark: the terrain below fills the view; the hand in front.
            new FarScene("far_below", EYE, 180, 50, 6000),
            // Out to the horizon: the far view fades into the sky; the red tower in front of it, the orange one far off.
            new FarScene("far_horizon", EYE, 180, 8, 6000),
            // West through the glass wall: without a shader pack the terrain shows through it.
            new FarScene("far_glass", EYE, 90, 35, 6000),
            // Sunset: the terrain darker, its far edge fading into the sunset sky.
            new FarScene("far_dusk", EYE, 180, 20, 12600),
            // In a surge's fog: as faint as the sky is.
            new FarScene("far_fog", EYE, 180, 50, 6000));
    /** Pictures named so are taken in fog as thick as a surge's ({@link #FOG} blocks), or blinded. */
    private static final String IN_FOG = "_fog", BLIND = "_blind";
    private static final float FOG = 40;
    /** The shard's tiles by level of detail, kept from the first world for the far pictures in the second. */
    private static final java.util.Map<Integer, TerrainTile> captured = new java.util.concurrent.ConcurrentHashMap<>();
    /** The far pictures being taken: first from the ground, then in the void world. */
    private static List<FarScene> pictures = List.of();
    private static int farIndex = -1, taken;
    private static long cpuSum, gpuSum;
    private static int cpuFrames, gpuFrames;

    // A stand-in for the ark's hull, seen from the ground. Built above the nether's roof, so the overworld's pictures
    // hold its silhouette and no real block of it (nor Distant Horizons' level of detail of one).
    private static final ResourceLocation HULL_ID = ApocMap.id("scenes/hull");
    private static final BlockPos HULL = new BlockPos(0, 160, 0);
    private static final int HULL_LENGTH = 160, HULL_WIDTH = 56, HULL_HEIGHT = 60;
    private static volatile boolean hullSampled;

    private static volatile Stage stage = Stage.TITLE;
    private static int ticks, frames, index = -1;
    private static volatile int generated;
    private static volatile long generateNanos;
    private static ShardPos shard;
    private static BlockPos spawn = BlockPos.ZERO;
    @Nullable
    private static CompletableFuture<SurveyReport> survey;
    @Nullable
    private static TerrainMapWidget map;
    private static final List<MapOverlays.Marker> picked = new ArrayList<>();
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        // The cursor sits in the middle of the window: no tooltip, except where the scene is about picking.
        SCENES.add(new Scene("region", m -> m.tooltips(false).viewport().fit(shard.minBlockX(), shard.minBlockZ(), shard.minBlockX() + 512, shard.minBlockZ() + 512)));
        SCENES.add(new Scene("close", m -> {
            m.viewport().zoom(0.5);
            m.viewport().center(spawn.getX(), spawn.getZ());
        }));
        SCENES.add(new Scene("wide", m -> m.viewport().fit(shard.minBlockX() - 768, shard.minBlockZ() - 768, shard.minBlockX() + 1280, shard.minBlockZ() + 1280)));
        SCENES.add(new Scene("pick", m -> {
            m.tooltips(true).viewport().fit(shard.minBlockX(), shard.minBlockZ(), shard.minBlockX() + 512, shard.minBlockZ() + 512);
            // A click a quarter of the way in from the north-west corner, as a player choosing a landing would.
            double x = m.toScreenX(shard.minBlockX() + 128), y = m.toScreenY(shard.minBlockZ() + 128);
            m.mouseClicked(x, y, 0);
            m.mouseReleased(x, y, 0);
        }));
    }

    private MapScenes() {}

    @SubscribeEvent
    static void clientTick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.options.renderDistance().set(RENDER_DISTANCE);
                    // Distant Horizons turns vanilla's clouds off and the game saves that: on again for a run without it.
                    mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.FANCY);
                    // The window may not have focus while the scenes run; a paused game would stop generating.
                    mc.options.pauseOnLostFocus = false;
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    MinecraftServer server = mc.getSingleplayerServer();
                    stage = Stage.STARTING;
                    server.execute(() -> {
                        ServerLevel level = server.overworld();
                        level.setDayTime(6000);
                        level.setWeatherParameters(6000, 0, false, false);
                        spawn = level.getSharedSpawnPos();
                        shard = ShardPos.ofBlock(spawn.getX(), spawn.getZ());
                        LOG.info("apoc-map scenes: generating shard {} around spawn {}", shard, spawn);
                        stage = Stage.GENERATING;
                    });
                }
            }
            case UNLOADING -> {
                if (++ticks >= UNLOAD_TICKS) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    stage = Stage.SURVEYING;
                    server.execute(() -> {
                        ServerLevel level = server.overworld();
                        ChunkPos from = new ChunkPos(shard.minChunkX(), shard.minChunkZ());
                        ChunkPos to = new ChunkPos(shard.minChunkX() + ShardPos.SIZE_CHUNKS - 1, shard.minChunkZ() + ShardPos.SIZE_CHUNKS - 1);
                        survey = TerrainSummary.survey(level, from, to).whenComplete((r, e) -> report(level, r));
                    });
                }
            }
            case SURVEYING -> {
                if (survey != null && survey.isDone()) {
                    map = new TerrainMapWidget(0, 0, 100, 100, Level.OVERWORLD)
                            .grid(128)
                            .addOverlay(MapOverlays.cells(128, (cx, cz) -> tinted(cx, cz) ? 0x40FF3030 : 0))
                            .addOverlay(MapOverlays.outline(shard.minBlockX(), shard.minBlockZ(), shard.minBlockX() + 511, shard.minBlockZ() + 511, 0xFFFFD040))
                            .addOverlay(MapOverlays.marker(spawn.getX(), spawn.getZ(), 0xFF40C0FF, Component.literal("Spawn")))
                            .addOverlay(MapOverlays.markers(() -> picked))
                            .addOverlay(MapOverlays.localPlayer())
                            .onPick(p -> {
                                LOG.info("apoc-map scenes: picked {}", p);
                                picked.clear();
                                picked.add(new MapOverlays.Marker(p.blockX(), p.blockZ(), 0xFFFFFFFF, Component.literal("Landing")));
                            });
                    mc.setScreen(new MapScreen(map));
                    stage = Stage.SCENES;
                    next();
                }
            }
            case SCENES -> ticks++;
            case FAR -> {
                ticks++;
                keepFlying(mc);
                FarScene scene = pictures.get(farIndex);
                // A teleport sent while the client is still settling into the world can be lost: send it again.
                if (ticks % 40 == 0 && !atEye(mc, scene)) {
                    LOG.info("apoc-map scene {}: not at the eye yet (at {}, pitch {}, flying {}, alive {}); sending again", scene.name(),
                            mc.player == null ? null : mc.player.position(), mc.player == null ? 0 : mc.player.getXRot(),
                            mc.player != null && mc.player.getAbilities().flying, mc.player != null && mc.player.isAlive());
                    sendToEye(mc, scene);
                }
            }
            case HULL -> {
                if (hullSampled) startPictures(groundScenes());
            }
            case LEAVING -> {
                // As the pause menu's "Save and Quit to Title" does.
                mc.level.disconnect();
                mc.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.literal("apoc-map")));
                mc.setScreen(new TitleScreen());
                stage = Stage.VOID_TITLE;
            }
            case VOID_TITLE -> {
                if (mc.screen instanceof TitleScreen) {
                    createVoidWorld(mc);
                    stage = Stage.VOID_LOADING;
                }
            }
            case VOID_LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        ServerLevel level = server.overworld();
                        level.setDayTime(6000);
                        level.setWeatherParameters(6000, 0, false, false);
                        box(level, TOWER, 2, 80, 2, net.minecraft.world.level.block.Blocks.RED_CONCRETE.defaultBlockState());
                        box(level, FAR_TOWER, 3, 300, 3, net.minecraft.world.level.block.Blocks.ORANGE_CONCRETE.defaultBlockState());
                        box(level, FAR_SLAB, 20, 1, 20, net.minecraft.world.level.block.Blocks.YELLOW_CONCRETE.defaultBlockState());
                        box(level, DECK.offset(0, 0, 4), 6, 1, 5, net.minecraft.world.level.block.Blocks.LIME_CONCRETE.defaultBlockState());
                        box(level, GLASS, 0, 17, 8, net.minecraft.world.level.block.Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState());
                    });
                    // The surveyed shard, repeated 5 × 5 times, centred under the eye and FAR_DROP blocks lower
                    // (-Dapoc.map.scenes.noFar leaves it out: the same pictures without the far view, to compare).
                    int r = FAR_REPEAT * ShardPos.SIZE_BLOCKS;
                    if (System.getProperty("apoc.map.scenes.noFar") == null) dev.apoc.map.client.FarTerrain.show(new dev.apoc.map.client.FarTerrain.FarView(
                            (pos, lod) -> Math.abs(pos.x() - shard.x()) <= FAR_REPEAT && Math.abs(pos.z() - shard.z()) <= FAR_REPEAT ? captured.get(lod) : null,
                            Level.OVERWORLD, shard.minBlockX() - r, shard.minBlockZ() - r, shard.minBlockX() + ShardPos.SIZE_BLOCKS + r - 1,
                            shard.minBlockZ() + ShardPos.SIZE_BLOCKS + r - 1, new Vec3(-shard.minBlockX() - 256, -FAR_DROP, -shard.minBlockZ() - 256),
                            dev.apoc.map.client.FarTerrain.FarView.DEFAULT_RADIUS));
                    startPictures(FAR_SCENES);
                }
            }
            case WARMING -> {
                keepFlying(mc);
                if (++ticks >= (net.neoforged.fml.ModList.get().isLoaded("distanthorizons") ? FAR_WARM_UP_DH : FAR_WARM_UP)) {
                    stage = Stage.FAR;
                    ticks = 0;
                    frames = 0;
                }
            }
            default -> {}
        }
    }

    private static void startPictures(List<FarScene> list) {
        pictures = list;
        farIndex = -1;
        stage = Stage.WARMING;
        nextFar();
    }

    /** Moves the player (flying) to the next far scene's eye and sets the mesh up for it; quits after the last. */
    private static void nextFar() {
        Minecraft mc = Minecraft.getInstance();
        frames = 0;
        ticks = 0;
        farIndex++;
        if (farIndex >= pictures.size()) {
            if (pictures != FAR_SCENES) {
                // On to the view from the ark, in a world of its own with nothing below.
                dev.apoc.map.client.FarTerrain.hideSilhouette(HULL_ID);
                stage = Stage.LEAVING;
                return;
            }
            stage = Stage.DONE;
            LOG.info("apoc-map scenes done: {} pictures in {}", taken, mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        FarScene scene = pictures.get(farIndex);
        LOG.info("apoc-map scene {}", scene.name());
        cpuSum = gpuSum = cpuFrames = gpuFrames = 0;
        if (scene.silhouette() != null && System.getProperty("apoc.map.scenes.noFar") == null) {
            dev.apoc.map.client.FarTerrain.showSilhouette(dev.apoc.map.client.FarTerrain.SilhouetteView.of(HULL_ID, Level.OVERWORLD, scene.silhouette()));
        }
        sendToEye(mc, scene);
    }

    /** Puts the player (flying) at a far scene's eye, from the server. */
    private static void sendToEye(Minecraft mc, FarScene scene) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            server.overworld().setDayTime(scene.dayTime());
            for (net.minecraft.server.level.ServerPlayer p : server.getPlayerList().getPlayers()) {
                // Into the air first: a player told to fly while standing on the ground stops flying at once.
                p.teleportTo(server.overworld(), scene.eye().x, scene.eye().y, scene.eye().z, scene.yaw(), scene.pitch());
                p.getAbilities().flying = true;
                p.onUpdateAbilities();
                p.removeAllEffects();
                if (scene.name().endsWith(BLIND)) {
                    p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, -1, 0, false, false));
                }
            }
        });
    }

    /** As raid's surge closes the fog in. */
    @SubscribeEvent
    static void fog(net.neoforged.neoforge.client.event.ViewportEvent.RenderFog event) {
        if (!ENABLED || stage != Stage.FAR || !pictures.get(farIndex).name().endsWith(IN_FOG)) return;
        event.setFarPlaneDistance(FOG);
        event.setNearPlaneDistance(0);
        event.setFogShape(com.mojang.blaze3d.shaders.FogShape.SPHERE);
        event.setCanceled(true); // the changed distances only apply to a cancelled event
    }

    /** Whether the client's player has reached the far scene's eye and hovers there, at the scene's time of day. */
    private static boolean atEye(Minecraft mc, FarScene scene) {
        return mc.player != null && mc.player.isAlive() && mc.player.getAbilities().flying
                && mc.player.position().distanceTo(scene.eye()) < 0.5 && Math.abs(mc.player.getXRot() - scene.pitch()) < 0.5f
                // The time of day reaches the client up to a second later.
                && mc.level != null && mc.level.getDayTime() == scene.dayTime();
    }

    /** The hull: a keel curving up to both ends and to the sides, a deck, and a bridge towards the stern (west). */
    private static void buildHull(ServerLevel level) {
        var keel = net.minecraft.world.level.block.Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        var deck = net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState();
        var bridge = net.minecraft.world.level.block.Blocks.WHITE_CONCRETE.defaultBlockState();
        for (int x = 0; x < HULL_LENGTH; x++) {
            double u = (x + 0.5) / HULL_LENGTH * 2 - 1, half = HULL_WIDTH / 2.0 * Math.sqrt(1 - u * u);
            for (int z = 0; z < HULL_WIDTH; z++) {
                double across = z + 0.5 - HULL_WIDTH / 2.0;
                if (Math.abs(across) > half) continue;
                double v = across / half;
                hullBlock(level, x, (int) (20 * (0.5 * u * u + 0.5 * v * v)), z, keel);
                hullBlock(level, x, 22, z, deck);
                if (u > -0.7 && u < -0.2 && Math.abs(across) < 10) hullBlock(level, x, 44, z, bridge);
                if (u > -0.5 && u < -0.4 && Math.abs(across) < 4) hullBlock(level, x, HULL_HEIGHT - 1, z, bridge);
            }
        }
    }

    private static void hullBlock(ServerLevel level, int x, int y, int z, net.minecraft.world.level.block.state.BlockState state) {
        level.setBlock(HULL.offset(x, y, z), state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
    }

    /** A place to look at the hull from: feet, a direction (unit, level), and how steeply the ridge in that direction rises. */
    private record Lookout(Vec3 feet, double dx, double dz, double elevation, double distance) {
        FarScene scene(String name, double pitch, long dayTime, double away, double up) {
            Vec3 c = feet.add(dx * away, 1.62 + up, dz * away);
            return new FarScene(name, feet, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) pitch, dayTime,
                    c.subtract(HULL_LENGTH / 2.0, HULL_HEIGHT / 2.0, HULL_WIDTH / 2.0));
        }
    }

    /**
     * Where in the surveyed shard a ridge {@code from} to {@code to} blocks off rises highest above everything nearer (but
     * no more than 25 degrees: a ridge, not a cliff in front), looking roughly north or south (the hull lies east to west,
     * so broadside on). With {@code open}, the opposite: where nothing up to {@code to} blocks off rises at all.
     */
    private static Lookout lookout(double from, double to, boolean open) {
        TerrainTile t = captured.get(0);
        int step = TerrainTile.step(0);
        Lookout best = null;
        double bestRise = Double.NEGATIVE_INFINITY;
        for (int sz = 2; sz < t.side() - 2; sz += 4) {
            for (int sx = 2; sx < t.side() - 2; sx += 4) {
                if (!t.known(sx, sz)) continue;
                Vec3 feet = new Vec3(shard.minBlockX() + sx * step + 2.5, t.height(sx, sz) + 2, shard.minBlockZ() + sz * step + 2.5);
                for (int k = -4; k <= 4; k++) {
                    for (int sign = -1; sign <= 1; sign += 2) {
                        double a = Math.toRadians(k * 10), dx = Math.sin(a), dz = sign * Math.cos(a), near = 0, ridge = Double.NEGATIVE_INFINITY, at = 0;
                        for (double d = 6; d <= to; d += step) {
                            int x = (int) Math.floor((feet.x + dx * d - shard.minBlockX()) / step), z = (int) Math.floor((feet.z + dz * d - shard.minBlockZ()) / step);
                            if (x < 0 || z < 0 || x >= t.side() || z >= t.side() || !t.known(x, z)) break;
                            double e = Math.atan2(t.height(x, z) - feet.y - 1.62, d);
                            if (d < from) near = Math.max(near, e);
                            else if (e > ridge) {
                                ridge = e;
                                at = d;
                            }
                        }
                        double rise = open ? -Math.max(near, ridge) : ridge - near;
                        if (rise > bestRise && (open ? at > to / 2 : ridge < Math.toRadians(25))) {
                            bestRise = rise;
                            best = new Lookout(feet, dx, dz, ridge, at);
                        }
                    }
                }
            }
        }
        LOG.info("apoc-map scenes: a ridge {} blocks off, {} degrees up and {} above what is nearer, seen from {}", (int) best.distance,
                (int) Math.toDegrees(best.elevation), (int) Math.toDegrees(bestRise), best.feet);
        return best;
    }

    /** The hull's silhouette from the ground, in the surveyed world. */
    private static List<FarScene> groundScenes() {
        // A ridge vanilla draws, and one beyond the render distance, which only Distant Horizons draws.
        Lookout near = lookout(50, 150, false), far = lookout(220, 480, false), open = lookout(20, 250, true);
        double nearPitch = -Math.toDegrees(near.elevation), farPitch = -Math.toDegrees(far.elevation);
        return List.of(
                // The hull's middle level with the ridge: its lower half behind it.
                near.scene("sil_ridge", nearPitch, 6000, 420, 420 * Math.tan(near.elevation)),
                // The same with the far ridge: whole where nothing draws that ridge, half hidden where Distant Horizons does.
                far.scene("sil_ridge_far", farPitch, 6000, 540, 540 * Math.tan(far.elevation)),
                // As it would hang over a region, above the clouds: at noon and at sunset.
                open.scene("sil_high", -25, 6000, 500, 240),
                open.scene("sil_dusk", -25, 12600, 500, 240),
                // Nearly overhead: its underside.
                open.scene("sil_over", -70, 6000, 80, 280),
                // As sil_high, in a surge's fog: hardly there; and blinded: not there.
                open.scene("sil_high" + IN_FOG, -25, 6000, 500, 240),
                open.scene("sil_high" + BLIND, -25, 6000, 500, 240));
    }

    /** Fills a box of {@code state}: x and z {@code rx}, {@code rz} each way of {@code base}, {@code height} blocks up. */
    private static void box(ServerLevel level, BlockPos base, int rx, int height, int rz, net.minecraft.world.level.block.state.BlockState state) {
        for (int y = 0; y < height; y++) {
            for (int dz = -rz; dz <= rz; dz++) {
                for (int dx = -rx; dx <= rx; dx++) level.setBlockAndUpdate(base.offset(dx, y, dz), state);
            }
        }
    }

    /** The eye hangs in the void: once in the air, the player keeps flying (the client tells the server). */
    private static void keepFlying(Minecraft mc) {
        if (mc.player != null && !mc.player.onGround() && !mc.player.getAbilities().flying) {
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
        }
    }

    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!ENABLED || stage != Stage.GENERATING) return;
        ServerLevel level = event.getServer().overworld();
        long start = System.nanoTime(), deadline = start + GENERATE_NANOS;
        while (generated < ShardPos.SIZE_CHUNKS * ShardPos.SIZE_CHUNKS && System.nanoTime() < deadline) {
            int i = generated;
            level.getChunk(shard.minChunkX() + i % ShardPos.SIZE_CHUNKS, shard.minChunkZ() + i / ShardPos.SIZE_CHUNKS);
            generated = i + 1;
        }
        generateNanos += System.nanoTime() - start;
        if (generated >= ShardPos.SIZE_CHUNKS * ShardPos.SIZE_CHUNKS) {
            LOG.info("apoc-map bench: generated {} chunks in {} ms of server time", generated, generateNanos / 1_000_000);
            ticks = 0;
            stage = Stage.UNLOADING;
        }
    }

    /** The demo's tinted cells (as raid might tint regions by tier): a chequer over the shard's east half. */
    private static boolean tinted(int cellX, int cellZ) {
        int x = cellX * 128 - shard.minBlockX(), z = cellZ * 128 - shard.minBlockZ();
        return x >= 256 && x < 512 && z >= 0 && z < 512 && (cellX + cellZ & 1) == 0;
    }

    private static void report(ServerLevel level, @Nullable SurveyReport r) {
        if (r == null) {
            LOG.warn("apoc-map bench: the survey did not finish");
            return;
        }
        LOG.info("apoc-map bench: survey of one shard (32 x 32 chunks): {}", r);
        for (int lod = 0; lod < TerrainTile.LEVELS; lod++) {
            TerrainTile tile = TerrainSummary.tile(level, shard, lod);
            if (tile != null) captured.put(lod, tile);
            if (tile != null) LOG.info("apoc-map bench: level of detail {} ({} x {} samples): {} bytes compressed", lod, tile.side(), tile.side(),
                    dev.apoc.map.TileCodec.encode(tile).length);
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (ENABLED && stage == Stage.FAR) {
            farFrame();
            return;
        }
        if (!ENABLED || stage != Stage.SCENES || map == null) return;
        if (!tilesArrived(map) && ticks < TILE_TIMEOUT) return;
        if (++frames < SETTLE_FRAMES) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-map-" + SCENES.get(index).name() + ".png";
        if (ticks >= TILE_TIMEOUT) LOG.warn("apoc-map scene {}: not every tile arrived", name);
        taken++;
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-map scene {}: {}", name, m.getString()));
        next();
    }

    private static void farFrame() {
        Minecraft mc = Minecraft.getInstance();
        FarScene scene = pictures.get(farIndex);
        if (!atEye(mc, scene)) {
            if (ticks >= TILE_TIMEOUT) throw new IllegalStateException("apoc-map scene " + scene.name() + ": the player never reached the eye");
            return;
        }
        if (scene.silhouette() != null && dev.apoc.map.client.SilhouetteClient.get(HULL_ID) == null) {
            if (ticks >= TILE_TIMEOUT) throw new IllegalStateException("apoc-map scene " + scene.name() + ": the silhouette never arrived");
            return;
        }
        if (++frames <= FAR_SETTLE_FRAMES) return;
        if (frames <= FAR_SETTLE_FRAMES + FAR_MEASURE_FRAMES) {
            cpuSum += dev.apoc.map.client.FarTerrain.lastMicros();
            cpuFrames++;
            long gpu = dev.apoc.map.client.FarTerrain.lastGpuMicros();
            if (gpu >= 0) {
                gpuSum += gpu;
                gpuFrames++;
            }
        }
        if (frames < FAR_SETTLE_FRAMES + FAR_MEASURE_FRAMES) return;
        String name = "apoc-map-" + scene.name() + ".png";
        taken++;
        LOG.info("apoc-map scene {}: composited {}; {} shards, {} quads, {} KB of meshes, {} silhouette quads; per frame {} us render thread, {} us GPU (mean of {} frames); "
                        + "render distance {}; GPU {}", name, dev.apoc.map.client.FarTerrain.lastTiming(), dev.apoc.map.client.FarTerrain.lastShards(),
                dev.apoc.map.client.FarTerrain.lastQuads(), dev.apoc.map.client.FarTerrain.meshBytes() / 1024, dev.apoc.map.client.FarTerrain.lastSilhouetteQuads(), cpuSum / cpuFrames,
                gpuFrames == 0 ? -1 : gpuSum / gpuFrames, cpuFrames, mc.options.getEffectiveRenderDistance(),
                com.mojang.blaze3d.platform.GlUtil.getRenderer());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-map scene {}: {}", name, m.getString()));
        nextFar();
    }

    private static void next() {
        frames = 0;
        ticks = 0;
        index++;
        if (index >= SCENES.size()) {
            // On to the ark's silhouette, seen from the ground of this world.
            mc().setScreen(null);
            stage = Stage.HULL;
            MinecraftServer server = mc().getSingleplayerServer();
            server.execute(() -> {
                ServerLevel nether = server.getLevel(Level.NETHER);
                buildHull(nether);
                long start = System.nanoTime();
                var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(HULL, HULL.offset(HULL_LENGTH - 1, HULL_HEIGHT - 1, HULL_WIDTH - 1));
                dev.apoc.map.Silhouettes.sample(nether, box, HULL_ID).whenComplete((sil, e) -> {
                    if (e != null) throw new IllegalStateException("the hull's silhouette", e);
                    LOG.info("apoc-map bench: silhouette of a {} x {} x {} hull: {} of {} columns, {} bytes, sampled in {} ms", HULL_LENGTH, HULL_HEIGHT, HULL_WIDTH,
                            sil.filled(), sil.cellsX() * sil.cellsZ(), sil.encode().length, (System.nanoTime() - start) / 1_000_000);
                    hullSampled = true;
                });
            });
            return;
        }
        LOG.info("apoc-map scene {}", SCENES.get(index).name());
        SCENES.get(index).setUp().accept(map);
    }

    /** Whether every shard in view has its answer at the level of detail the map draws. */
    private static boolean tilesArrived(TerrainMapWidget m) {
        int lod = m.viewport().lod(Minecraft.getInstance().getWindow().getGuiScale());
        ShardPos from = ShardPos.ofBlock((int) Math.floor(m.minVisibleX()), (int) Math.floor(m.minVisibleZ()));
        ShardPos to = ShardPos.ofBlock((int) Math.floor(m.maxVisibleX()), (int) Math.floor(m.maxVisibleZ()));
        for (int z = from.z(); z <= to.z(); z++) {
            for (int x = from.x(); x <= to.x(); x++) {
                TerrainClient.Status s = TerrainClient.status(Level.OVERWORLD, new ShardPos(x, z), lod);
                if (s == TerrainClient.Status.UNKNOWN || s == TerrainClient.Status.WAITING) return false;
            }
        }
        return true;
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    /** A flat world of nothing but air (vanilla's "The Void" preset), noon, clear: the sky the ark would hang in. */
    private static void createVoidWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-map-void", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the void world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(SEED, false, false), access -> {
            var flat = access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
            var empty = access.registryOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET)
                    .getHolderOrThrow(net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorPresets.THE_VOID).value().settings();
            return flat.replaceOverworldGenerator(access, new net.minecraft.world.level.levelgen.FlatLevelSource(empty));
        }, new TitleScreen());
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-map-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(SEED, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** The map nearly full-screen, over the world; not a pause screen, so the server keeps answering. */
    private static final class MapScreen extends Screen {
        private final TerrainMapWidget map;

        MapScreen(TerrainMapWidget map) {
            super(Component.literal("apoc-map"));
            this.map = map;
        }

        @Override
        protected void init() {
            map.setRectangle(width - 40, height - 40, 20, 20);
            addRenderableWidget(map);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
