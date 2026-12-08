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
 * ({@code screenshots/apoc-map-<scene>.png} in the run directory). Then it leaves for a second, empty world (the void
 * preset: sky all round, as around the ark) and photographs the surveyed shard drawn there as a far mesh
 * ({@code FarTerrain}) from a few eyes, logging how many quads it drew and how long that took, and quits.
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

    private enum Stage { TITLE, LOADING, STARTING, GENERATING, UNLOADING, SURVEYING, SCENES, LEAVING, VOID_TITLE, VOID_LOADING, VOID_WARMING, FAR, DONE }

    private record Scene(String name, Consumer<TerrainMapWidget> setUp) {}

    /**
     * A picture of the far mesh from the void world: where the eye is, which way it looks, and how the surveyed shard
     * is drawn: its centre under 0,0 and its heights {@link #FAR_DROP} lower, {@code half} blocks each way of its centre,
     * in a layer of the frame.
     */
    private record FarScene(String name, Vec3 eye, float yaw, float pitch, double scale, int lod, int half,
                            dev.apoc.map.client.FarTerrain.Layer layer) {}

    /** Render distance for every picture, in chunks: vanilla's terrain fog ends at 192 blocks. */
    private static final int RENDER_DISTANCE = 12;
    /** How much lower the far mesh lies than the terrain it was surveyed from. */
    private static final int FAR_DROP = 100;
    /** Ticks in the void world before the first far picture: Iris rebuilds its pipeline on joining. */
    private static final int FAR_WARM_UP = 100;
    /** Frames per far picture: shader packs blend frames over time. */
    private static final int FAR_SETTLE_FRAMES = 60;
    /**
     * Real blocks in the void world, so the pictures show what covers what: a red tower 130–180 blocks in front of the
     * eye that looks out over the shard, and a lime platform 120 blocks under the eye that looks straight down. Both lie
     * between where a mesh scaled about the eye is drawn and where its terrain really is.
     */
    private static final BlockPos TOWER = new BlockPos(0, 60, -200), PLATFORM = new BlockPos(0, 60, 0);
    private static final List<FarScene> FAR_SCENES = List.of(
            // Looking out over the whole shard from below the clouds, at true size: most of it beyond the render distance.
            new FarScene("far_true", new Vec3(0, 180, -330), 0, 25, 1, 1, 256, dev.apoc.map.client.FarTerrain.Layer.IN_WORLD),
            // The same, drawn at 0.3 about the eye as a backdrop: the same picture, inside the fog; the tower in front.
            new FarScene("far_scaled", new Vec3(0, 180, -330), 0, 25, 0.3, 1, 256, dev.apoc.map.client.FarTerrain.Layer.BACKDROP),
            // The same, but drawn among the world's geometry: the scaled mesh hides the tower, which really is nearer.
            new FarScene("far_scaled_in_world", new Vec3(0, 180, -330), 0, 25, 0.3, 1, 256, dev.apoc.map.client.FarTerrain.Layer.IN_WORLD),
            // Above the middle of a 256-block square at the finest level: every corner within 182 blocks across and 160
            // up or down, so all of it inside vanilla's fog (which starts at 173 and ends at 192 at this distance).
            new FarScene("far_close", new Vec3(0, 110, 0), 0, 50, 1, 0, 128, dev.apoc.map.client.FarTerrain.Layer.IN_WORLD),
            // Straight down, as from an ark's deck, drawn at 0.4 about the eye as a backdrop; the platform on top.
            new FarScene("far_below", new Vec3(0, 180, 0), 0, 90, 0.4, 1, 256, dev.apoc.map.client.FarTerrain.Layer.BACKDROP));
    /** The shard's tiles by level of detail, kept from the first world for the far pictures in the second. */
    private static final java.util.Map<Integer, TerrainTile> captured = new java.util.concurrent.ConcurrentHashMap<>();
    private static int farIndex = -1;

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
                FarScene scene = FAR_SCENES.get(farIndex);
                // A teleport sent while the client is still settling into the world can be lost: send it again.
                if (ticks % 40 == 0 && !atEye(mc, scene)) {
                    LOG.info("apoc-map scene {}: not at the eye yet (at {}, pitch {}, flying {}, alive {}); sending again", scene.name(),
                            mc.player == null ? null : mc.player.position(), mc.player == null ? 0 : mc.player.getXRot(),
                            mc.player != null && mc.player.getAbilities().flying, mc.player != null && mc.player.isAlive());
                    sendToEye(mc, scene);
                }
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
                    stage = Stage.VOID_WARMING;
                    ticks = 0;
                    server.execute(() -> {
                        ServerLevel level = server.overworld();
                        level.setDayTime(6000);
                        level.setWeatherParameters(6000, 0, false, false);
                        for (int y = 0; y < 80; y++) {
                            for (int dz = -2; dz <= 2; dz++) {
                                for (int dx = -2; dx <= 2; dx++) level.setBlockAndUpdate(TOWER.offset(dx, y, dz), net.minecraft.world.level.block.Blocks.RED_CONCRETE.defaultBlockState());
                            }
                        }
                        for (int dz = -7; dz <= 7; dz++) {
                            for (int dx = -7; dx <= 7; dx++) level.setBlockAndUpdate(PLATFORM.offset(dx, 0, dz), net.minecraft.world.level.block.Blocks.LIME_CONCRETE.defaultBlockState());
                        }
                    });
                    dev.apoc.map.client.FarTerrain.show(new dev.apoc.map.client.FarTerrain.FarView((pos, lod) -> pos.equals(shard) ? captured.get(lod) : null,
                            Level.OVERWORLD, shard.minBlockX(), shard.minBlockZ(), shard.minBlockX() + ShardPos.SIZE_BLOCKS - 1, shard.minBlockZ() + ShardPos.SIZE_BLOCKS - 1,
                            new Vec3(-shard.minBlockX() - 256, -FAR_DROP, -shard.minBlockZ() - 256), 1, 1, dev.apoc.map.client.FarTerrain.Layer.IN_WORLD));
                    nextFar();
                }
            }
            case VOID_WARMING -> {
                keepFlying(mc);
                if (++ticks >= FAR_WARM_UP) {
                    stage = Stage.FAR;
                    ticks = 0;
                    frames = 0;
                }
            }
            default -> {}
        }
    }

    /** Moves the player (flying) to the next far scene's eye and sets the mesh up for it; quits after the last. */
    private static void nextFar() {
        Minecraft mc = Minecraft.getInstance();
        frames = 0;
        ticks = 0;
        farIndex++;
        if (farIndex >= FAR_SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-map scenes done: {} pictures in {}", SCENES.size() + FAR_SCENES.size(), mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        FarScene scene = FAR_SCENES.get(farIndex);
        LOG.info("apoc-map scene {}", scene.name());
        var view = dev.apoc.map.client.FarTerrain.shown();
        int cx = shard.minBlockX() + 256, cz = shard.minBlockZ() + 256;
        dev.apoc.map.client.FarTerrain.show(view.area(cx - scene.half(), cz - scene.half(), cx + scene.half() - 1, cz + scene.half() - 1)
                .with(scene.scale(), scene.lod(), scene.layer()));
        sendToEye(mc, scene);
    }

    /** Puts the player (flying) at a far scene's eye, from the server. */
    private static void sendToEye(Minecraft mc, FarScene scene) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            for (net.minecraft.server.level.ServerPlayer p : server.getPlayerList().getPlayers()) {
                // Into the air first: a player told to fly while standing on the ground stops flying at once.
                p.teleportTo(server.overworld(), scene.eye().x, scene.eye().y, scene.eye().z, scene.yaw(), scene.pitch());
                p.getAbilities().flying = true;
                p.onUpdateAbilities();
            }
        });
    }

    /** Whether the client's player has reached the far scene's eye, and hovers there. */
    private static boolean atEye(Minecraft mc, FarScene scene) {
        return mc.player != null && mc.player.isAlive() && mc.player.getAbilities().flying
                && mc.player.position().distanceTo(scene.eye()) < 0.5 && Math.abs(mc.player.getXRot() - scene.pitch()) < 0.5f;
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
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-map scene {}: {}", name, m.getString()));
        next();
    }

    private static void farFrame() {
        Minecraft mc = Minecraft.getInstance();
        FarScene scene = FAR_SCENES.get(farIndex);
        if (!atEye(mc, scene)) {
            if (ticks >= TILE_TIMEOUT) throw new IllegalStateException("apoc-map scene " + scene.name() + ": the player never reached the eye");
            return;
        }
        if (++frames < FAR_SETTLE_FRAMES) return;
        String name = "apoc-map-" + scene.name() + ".png";
        LOG.info("apoc-map scene {}: {} quads, {} us to draw, render distance {}", name, dev.apoc.map.client.FarTerrain.lastQuads(),
                dev.apoc.map.client.FarTerrain.lastMicros(), mc.options.getEffectiveRenderDistance());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-map scene {}: {}", name, m.getString()));
        nextFar();
    }

    private static void next() {
        frames = 0;
        ticks = 0;
        index++;
        if (index >= SCENES.size()) {
            // On to the far mesh, in a world of its own with nothing below.
            mc().setScreen(null);
            stage = Stage.LEAVING;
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
