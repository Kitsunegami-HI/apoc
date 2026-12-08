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
 * ("apoc-map bench"), then opens a screen with the map, takes each picture
 * ({@code screenshots/apoc-map-<scene>.png} in the run directory) and quits.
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

    private enum Stage { TITLE, LOADING, STARTING, GENERATING, UNLOADING, SURVEYING, SCENES, DONE }

    private record Scene(String name, Consumer<TerrainMapWidget> setUp) {}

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
            default -> {}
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
            if (tile != null) LOG.info("apoc-map bench: level of detail {} ({} x {} samples): {} bytes compressed", lod, tile.side(), tile.side(),
                    dev.apoc.map.TileCodec.encode(tile).length);
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES || map == null) return;
        if (!tilesArrived(map) && ticks < TILE_TIMEOUT) return;
        if (++frames < SETTLE_FRAMES) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-map-" + SCENES.get(index).name() + ".png";
        if (ticks >= TILE_TIMEOUT) LOG.warn("apoc-map scene {}: not every tile arrived", name);
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-map scene {}: {}", name, m.getString()));
        next();
    }

    private static void next() {
        frames = 0;
        ticks = 0;
        index++;
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-map scenes done: {} pictures in {}", SCENES.size(), Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"));
            Minecraft.getInstance().stop();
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
