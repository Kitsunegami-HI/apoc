package dev.apoc.land.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.LandConfig;
import dev.apoc.land.look.Look;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): each look of the land nearest the spawn of a fresh ordinary world, at eye height four
 * ways and from the air. {@code ./gradlew :apoc-land:runClient -PlandScenes=<seed>[,...]}; the pictures are {@code
 * <seed>-<look>-<shot>.png} in {@code -PlandOut=<dir>}. The log has how much of the land each look is, how long its chunks
 * took to make and how fast each picture is drawn. {@code -PlandPlain}: the game's own land, looked at from the same places.
 */
@EventBusSubscriber(modid = ApocLand.MODID, value = Dist.CLIENT)
public final class LandScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String SEEDS = System.getProperty("apoc.land.scenes"), OUT = System.getProperty("apoc.land.out"), ONLY = System.getProperty("apoc.land.only");
    private static final boolean PLAIN = System.getProperty("apoc.land.plain") != null;
    /** How far round the spawn the land is counted, how far a look is searched for, and how fine, in blocks. */
    private static final int COUNTED = 4096, STEP = 32;
    /** Chunks each way that are made and timed; and that must have reached the client before a picture. */
    private static final int SQUARE = 6, SEEN = 7;
    private static final int SETTLE_FRAMES = 60, SCENE_TICKS = 60, WAIT_TICKS = 1200, TIMED_FRAMES = 200;

    private record Shot(String name, Vec3 eye, Vec3 look) {}

    private record Place(String look, int x, int z) {}

    private enum Stage { TITLE, LOADING, MAKING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static final Deque<Long> seeds = new ArrayDeque<>();
    private static long seed, timing;
    private static final Deque<Place> places = new ArrayDeque<>();
    private static Place place;
    private static volatile List<Shot> shots;
    private static int ticks, frames, index;

    static {
        if (SEEDS != null) for (String s : SEEDS.split(",")) seeds.add(Long.parseLong(s.trim()));
    }

    private LandScenes() {}

    /** What the land is, and where. */
    @SubscribeEvent
    static void started(ServerStartedEvent event) {
        if (SEEDS == null) return;
        ServerLevel level = event.getServer().overworld();
        Map<String, Look> looks = new TreeMap<>();
        level.registryAccess().registryOrThrow(Look.KEY).entrySet().forEach(e -> looks.put(e.getKey().location().getPath(), e.getValue()));
        int n = 2 * COUNTED / STEP, sx = level.getSharedSpawnPos().getX() - COUNTED, sz = level.getSharedSpawnPos().getZ() - COUNTED, dry = 0;
        String[][] of = new String[n][n];
        Map<String, Integer> count = new TreeMap<>();
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) {
            Holder<Biome> biome = level.getNoiseBiome(sx + i * STEP >> 2, 20, sz + k * STEP >> 2);
            of[i][k] = looks.entrySet().stream().filter(l -> l.getValue().biomes().contains(biome)).map(Map.Entry::getKey).findFirst().orElse("-" + biome.unwrapKey().orElseThrow().location().getPath());
            if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER)) continue;
            dry++;
            count.merge(of[i][k], 1, Integer::sum);
        }
        StringBuilder all = new StringBuilder();
        int land = dry;
        count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(e -> all.append(String.format(Locale.ROOT, " %s %.1f%%", e.getKey(), 100.0 * e.getValue() / land)));
        LOG.info("Land scenes {}: of the dry land within {} blocks:{}", seed, COUNTED, all);
        places.clear();
        for (String look : looks.keySet()) {
            if (ONLY != null && !List.of(ONLY.split(",")).contains(look)) continue;
            Place best = null;
            double least = Double.MAX_VALUE;
            for (int i = 2; i < n - 2; i++) for (int k = 2; k < n - 2; k++) {
                int same = 0;
                for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) if (of[i + a][k + b].equals(look)) same++;
                double away = Math.hypot(i - n / 2.0, k - n / 2.0) + (25 - same) * 6;
                if (of[i][k].equals(look) && away < least) {
                    least = away;
                    best = new Place(look, sx + i * STEP, sz + k * STEP);
                }
            }
            if (best == null) LOG.info("Land scenes {}: no {} there", seed, look);
            else places.add(best);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (SEEDS == null) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    if (seeds.isEmpty()) {
                        stage = Stage.DONE;
                        LOG.info("Land scenes done");
                        mc.stop();
                        return;
                    }
                    LandConfig.LAND.set(!PLAIN);
                    mc.getWindow().setWindowed(1280, 720);
                    mc.options.guiScale().set(2);
                    mc.options.renderDistance().set(16);
                    mc.options.cloudStatus().set(CloudStatus.OFF);
                    mc.options.enableVsync().set(false);
                    mc.options.framerateLimit().set(260);
                    mc.resizeDisplay();
                    seed = seeds.remove();
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                go(mc);
            }
            case MAKING -> {
                if (shots == null) return;
                lockCamera(mc, shots.getFirst());
                ChunkPos at = new ChunkPos(place.x() >> 4, place.z() >> 4);
                if (ticks < WAIT_TICKS && !ChunkPos.rangeClosed(at, SEEN).allMatch(c -> mc.level.getChunkSource().hasChunk(c.x, c.z))) return;
                index = -1;
                stage = Stage.SHOOTING;
                next(mc);
            }
            case SHOOTING -> lockCamera(mc, shots.get(index));
            default -> {}
        }
    }

    /** To the next place, or out of this world. */
    private static void go(Minecraft mc) {
        if (places.isEmpty()) {
            stage = Stage.TITLE;
            mc.level.disconnect();
            mc.disconnect(new TitleScreen());
            return;
        }
        place = places.remove();
        shots = null;
        ticks = 0;
        stage = Stage.MAKING;
        MinecraftServer server = mc.getSingleplayerServer();
        Place to = place;
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(5000L);
            level.setWeatherParameters(12000, 0, false, false);
            ChunkPos at = new ChunkPos(to.x() >> 4, to.z() >> 4);
            long from = System.nanoTime();
            ChunkPos.rangeClosed(at, SQUARE).forEach(c -> level.getChunk(c.x, c.z));
            int made = (2 * SQUARE + 1) * (2 * SQUARE + 1);
            LOG.info(String.format(Locale.ROOT, "Land scenes %d: %s at %d, %d: %d chunks, %.1f ms each", seed, to.look(), to.x(), to.z(), made, (System.nanoTime() - from) / 1e6 / made));
            List<Shot> list = new ArrayList<>();
            Vec3 eye = eye(level, to.x(), to.z());
            for (int i = 0; i < 4; i++) list.add(new Shot(String.valueOf(i + 1), eye, eye.add(20 * Math.cos(0.4 + i * Math.PI / 2), 0.6, 20 * Math.sin(0.4 + i * Math.PI / 2))));
            list.add(new Shot("air", eye.add(-46, 42, -46), eye.add(10, -6, 10)));
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.setGameMode(GameType.SPECTATOR);
                p.teleportTo(level, eye.x, eye.y - 1.62, eye.z, 0, 0);
            }
            shots = list;
        });
    }

    /** Where one stands with the open round them: of the places near there the one with the fewest trees in the way. */
    private static Vec3 eye(ServerLevel level, int x, int z) {
        Vec3 best = null;
        int least = Integer.MAX_VALUE;
        for (int dx = -24; dx <= 24; dx += 3) for (int dz = -24; dz <= 24; dz += 3) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz), worse = level.getHeight(Heightmap.Types.WORLD_SURFACE, x + dx, z + dz) > y + 2 ? 20 : 0;
            for (int a = -4; a <= 4; a += 2) for (int b = -4; b <= 4; b += 2) worse += Math.min(4, Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx + a, z + dz + b) - y));
            if (!level.getFluidState(new net.minecraft.core.BlockPos(x + dx, y - 1, z + dz)).isEmpty()) worse += 100;
            // Not in the middle of high grass.
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (!level.isEmptyBlock(new net.minecraft.core.BlockPos(x + dx + a, y + 1, z + dz + b))) worse += a == 0 && b == 0 ? 60 : 6;
            if (worse >= least) continue;
            least = worse;
            best = new Vec3(x + dx + 0.5, y + 1.62, z + dz + 0.5);
        }
        return best;
    }

    private static void next(Minecraft mc) {
        if (++index >= shots.size()) {
            go(mc);
            return;
        }
        ticks = 0;
        frames = 0;
        timing = 0;
        lockCamera(mc, shots.get(index));
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (SEEDS == null || stage != Stage.SHOOTING || index < 0) return;
        Minecraft mc = Minecraft.getInstance();
        lockCamera(mc, shots.get(index));
        if (timing != 0) {
            if (++frames < TIMED_FRAMES) return;
            LOG.info(String.format(Locale.ROOT, "Land scenes %d: %s %s at %.0f frames a second", seed, place.look(), shots.get(index).name(), TIMED_FRAMES * 1e9 / (System.nanoTime() - timing)));
            next(mc);
            return;
        }
        if (++frames < SETTLE_FRAMES || ticks < SCENE_TICKS || !mc.levelRenderer.hasRenderedAllSections() && ticks < 6 * SCENE_TICKS) return;
        Path file = (OUT == null ? mc.gameDirectory.toPath().resolve("screenshots") : Path.of(OUT)).resolve(seed + "-" + place.look() + "-" + shots.get(index).name() + ".png");
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
        } catch (IOException e) {
            LOG.error("Land scenes: cannot write {}", file, e);
        }
        timing = System.nanoTime();
        frames = 0;
    }

    private static void lockCamera(Minecraft mc, Shot shot) {
        if (mc.player == null) return;
        Vec3 d = shot.look().subtract(shot.eye());
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90, pitch = (float) -(Mth.atan2(d.y, Math.hypot(d.x, d.z)) * Mth.RAD_TO_DEG);
        mc.player.getAbilities().flying = true;
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.setPos(shot.eye().x, shot.eye().y - mc.player.getEyeHeight(), shot.eye().z);
        mc.player.xo = mc.player.xOld = mc.player.getX();
        mc.player.yo = mc.player.yOld = mc.player.getY();
        mc.player.zo = mc.player.zOld = mc.player.getZ();
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void createWorld(Minecraft mc) {
        String name;
        try {
            name = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "land-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings("Land scenes", GameType.SPECTATOR, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(seed, true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), mc.screen);
    }
}
