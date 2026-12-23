package dev.apoc.city.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.sun.management.OperatingSystemMXBean;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Towns;
import dev.apoc.lib.service.TownQuery;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Highway;
import mcjty.lostcities.worldgen.street.PlannedRoadType;
import net.minecraft.FileUtil;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): the town nearest the spawn of a fresh ordinary world, from the air, from above, and
 * along its streets at eye height, by day. Run with {@code ./gradlew :apoc-city:runClient -PcityScenes=<seed>[,<seed>...]};
 * the pictures are {@code <seed>-<town>-<shot>.png} in {@code -PcityOut=<dir>}, run/screenshots without it. The log has
 * where the town is and how long its chunks took to make. {@code -PcityTowns=false} makes the same world without towns, for
 * the time of the same chunks ({@code -PcityAt=<chunk x>,<chunk z>}: round here, and not where the town is) and takes no pictures.
 */
@EventBusSubscriber(modid = ApocCity.MODID, value = Dist.CLIENT)
public final class CityScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String SEEDS = System.getProperty("apoc.city.scenes");
    private static final boolean TOWNS = Boolean.parseBoolean(System.getProperty("apoc.city.scenes.towns", "true"));
    private static final @Nullable String AT = System.getProperty("apoc.city.scenes.at"), OUT = System.getProperty("apoc.city.scenes.out"),
            LOOKS = System.getProperty("apoc.city.scenes.look");
    /** How far from the spawn a town is looked for, and how far round its centre chunks are made and timed, in chunks. */
    private static final int LOOK = 160, SQUARE = 10;
    /** How far round the centre must have reached the client before the first picture, and the most ticks waited for it. */
    private static final int SEEN = 14, WAIT_TICKS = 2400;
    private static final int SETTLE_FRAMES = 60, SCENE_TICKS = 80, STREETS = 6, DECKS = 3;

    private record Shot(String name, Vec3 eye, Vec3 look) {}

    /** A stretch of road, looked along from its first chunk. */
    private record Street(ChunkPos from, Direction way, int chunks) {}

    private enum Stage { TITLE, LOADING, GENERATING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static final Deque<Long> seeds = new ArrayDeque<>();
    private static long seed;
    private static volatile ChunkPos centre;
    private static volatile String name;
    private static volatile List<Shot> shots;
    private static int ticks = 0, frames = 0, sceneTicks = 0, index = -1;

    static {
        if (SEEDS != null) for (String s : SEEDS.split(",")) seeds.add(Long.parseLong(s.trim()));
    }

    private CityScenes() {}

    /** Before anybody is in the world: the town, and the time its chunks take. */
    @SubscribeEvent
    static void started(ServerStartedEvent event) {
        if (SEEDS == null) return;
        ServerLevel level = event.getServer().overworld();
        ChunkPos spawn = new ChunkPos(level.getSharedSpawnPos());
        List<TownQuery.Town> towns = TownQuery.get().towns(level, spawn, LOOK);
        LOG.info("City scenes {}: {} towns within {} chunks of the spawn at {}", seed, towns.size(), LOOK, level.getSharedSpawnPos().toShortString());
        for (TownQuery.Town t : towns.subList(0, Math.min(5, towns.size()))) LOG.info("City scenes {}: {} ({}), middle {}, radius {}", seed, t.name().getString(), t.id(), t.middle(0).toShortString(), t.radius());
        name = towns.isEmpty() ? "none" : towns.getFirst().id();
        centre = towns.isEmpty() ? spawn : towns.getFirst().centre();
        if ("highway".equals(AT)) centre = crossed(level, centre);
        else if (AT != null) centre = new ChunkPos(Integer.parseInt(AT.split(",")[0].trim()), Integer.parseInt(AT.split(",")[1].trim()));
        OperatingSystemMXBean system = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        long from = System.nanoTime(), work = system.getProcessCpuTime();
        int made = (2 * SQUARE + 1) * (2 * SQUARE + 1);
        ChunkPos.rangeClosed(centre, SQUARE).forEach(c -> level.getChunk(c.x, c.z));
        LOG.info(String.format(Locale.ROOT, "City scenes %d: %d chunks round %s in %.1f s: %.1f ms each, %.1f ms of processor time; %d of them town", seed, made, centre, (System.nanoTime() - from) / 1e9,
                (System.nanoTime() - from) / 1e6 / made, (system.getProcessCpuTime() - work) / 1e6 / made, ChunkPos.rangeClosed(centre, SQUARE).filter(c -> TownQuery.get().isTown(level, c)).count()));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (SEEDS == null) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    if (seeds.isEmpty()) {
                        stage = Stage.DONE;
                        LOG.info("City scenes done: pictures in {}", out(mc));
                        mc.stop();
                        return;
                    }
                    mc.getWindow().setWindowed(1280, 720);
                    mc.options.guiScale().set(2);
                    mc.options.renderDistance().set(24);
                    mc.options.cloudStatus().set(CloudStatus.OFF);
                    mc.resizeDisplay();
                    seed = seeds.remove();
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    if (!TOWNS) {
                        leave(mc);
                        return;
                    }
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.hideGui = true;
                    shots = null;
                    ServerLevel level = mc.getSingleplayerServer().overworld();
                    mc.getSingleplayerServer().execute(() -> {
                        level.setDayTime(4000L);
                        level.setWeatherParameters(6000, 0, false, false);
                        List<Shot> found = shots(level, centre);
                        put(mc.getSingleplayerServer(), found.getFirst());
                        shots = found;
                    });
                    stage = Stage.GENERATING;
                    ticks = 0;
                }
            }
            case GENERATING -> {
                if (shots == null) return;
                lockCamera(mc, shots.getFirst());
                boolean there = ChunkPos.rangeClosed(centre, SEEN).allMatch(c -> mc.level.getChunkSource().hasChunk(c.x, c.z));
                if (++ticks < WAIT_TICKS && !there) return;
                LOG.info("City scenes {}: {} after {} ticks", seed, there ? "all is there" : "not all is there", ticks);
                stage = Stage.SHOOTING;
                index = -1;
                next(mc);
            }
            case SHOOTING -> {
                if (index >= 0 && index < shots.size()) lockCamera(mc, shots.get(index));
                sceneTicks++;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (SEEDS == null || stage != Stage.SHOOTING) return;
        Minecraft mc = Minecraft.getInstance();
        if (index < 0 || index >= shots.size()) return;
        lockCamera(mc, shots.get(index));
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENE_TICKS || !mc.levelRenderer.hasRenderedAllSections() && sceneTicks < 10 * SCENE_TICKS) return;
        Path file = out(mc).resolve(seed + "-" + name + "-" + shots.get(index).name() + ".png");
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
            LOG.info("City scenes {}: {} from {}", seed, file.getFileName(), shots.get(index).eye());
        } catch (IOException e) {
            LOG.error("City scenes: cannot write {}", file, e);
        }
        next(mc);
    }

    private static Path out(Minecraft mc) {
        return OUT == null ? mc.gameDirectory.toPath().resolve("screenshots") : Path.of(OUT);
    }

    /** From above, from the air at an angle, then along the longest roads round the centre. */
    private static List<Shot> shots(ServerLevel level, ChunkPos centre) {
        IDimensionInfo of = Towns.of(level);
        List<Shot> list = new ArrayList<>();
        if (LOOKS != null) {
            for (String look : LOOKS.split(";")) {
                double[] v = Arrays.stream(look.split(",")).mapToDouble(Double::parseDouble).toArray();
                list.add(new Shot("look" + (list.size() + 1), new Vec3(v[0], v[1], v[2]), new Vec3(v[3], v[4], v[5])));
            }
            return list;
        }
        int ground = of == null ? level.getSeaLevel() : ground(of, centre);
        Vec3 middle = new Vec3(centre.getMiddleBlockX() + 0.5, ground, centre.getMiddleBlockZ() + 0.5);
        // First, so that what is waited for is what is round the middle.
        list.add(new Shot("above", middle.add(0, 260, 0.01), middle));
        list.add(new Shot("air", middle.add(-150, 110, 150), middle));
        if (of == null) return list;
        List<Street> streets = new ArrayList<>();
        for (int dx = -SQUARE; dx <= SQUARE; dx++) for (int dz = -SQUARE; dz <= SQUARE; dz++) for (Direction way : List.of(Direction.EAST, Direction.SOUTH)) {
            ChunkPos from = new ChunkPos(centre.x + dx, centre.z + dz);
            if (!road(of, from, 0, way) || road(of, from, -1, way) && (way == Direction.EAST ? dx : dz) > -SQUARE) continue;
            int chunks = 1;
            while (chunks <= 2 * SQUARE && road(of, from, chunks, way)) chunks++;
            // As often looked along from the other end.
            streets.add((dx + dz & 1) == 0 ? new Street(from, way, chunks) : new Street(new ChunkPos(from.x + (chunks - 1) * way.getStepX(), from.z + (chunks - 1) * way.getStepZ()), way.getOpposite(), chunks));
        }
        streets.sort(Comparator.comparingInt(Street::chunks).reversed());
        LOG.info("City scenes {}: {} stretches of road round the centre, the longest {} chunks", seed, streets.size(), streets.isEmpty() ? 0 : streets.getFirst().chunks());
        for (Street s : streets.subList(0, Math.min(STREETS, streets.size()))) {
            // Two chunks in, a little to one side, the way one walks.
            int in = Math.min(2, s.chunks() - 1);
            ChunkPos at = new ChunkPos(s.from().x + in * s.way().getStepX(), s.from().z + in * s.way().getStepZ());
            Vec3 eye = new Vec3(at.getMiddleBlockX() + 0.5, ground(of, at) + 1 + 1.62, at.getMiddleBlockZ() + 0.5).add(Vec3.atLowerCornerOf(s.way().getClockWise().getNormal()).scale(2));
            eye = new Vec3(eye.x, Math.max(eye.y, streetTop(level, eye)), eye.z);
            list.add(new Shot("street" + (list.size() - 1), eye, eye.add(Vec3.atLowerCornerOf(s.way().getNormal()).scale(20)).add(0, 1.5, 0)));
        }
        highways(of, centre, list);
        return list;
    }

    /** The highway next to the centre: along its deck, and along the street under it, in a few places two chunks apart. */
    private static void highways(IDimensionInfo of, ChunkPos centre, List<Shot> list) {
        List<ChunkPos> decks = ChunkPos.rangeClosed(centre, SQUARE).filter(c -> deck(of, c) >= 0).sorted(Comparator.comparingInt(c -> c.getChessboardDistance(centre))).toList();
        int n = 0;
        for (int i = 0; i < decks.size() && n < DECKS; i += 3) {
            ChunkPos c = decks.get(i);
            BuildingInfo info = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of);
            Vec3 way = info.getHighwayXLevel() >= 0 ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1), side = new Vec3(way.z, 0, way.x);
            Vec3 at = new Vec3(c.getMiddleBlockX() + 0.5, deck(of, c), c.getMiddleBlockZ() + 0.5);
            n++;
            list.add(new Shot("deck" + n, at.add(0, 2 + 1.62, 0), at.add(way.scale(20)).add(0, 2, 0)));
            list.add(new Shot("under" + n, new Vec3(at.x, info.getCityGroundLevel() + 1 + 1.62, at.z).add(side.scale(3)).add(way.scale(-12)), at.add(way.scale(8)).add(0, -6, 0)));
        }
    }

    /** The piece of a town nearest to {@code from} that a highway passes over; {@code from} itself if there is none. */
    private static ChunkPos crossed(ServerLevel level, ChunkPos from) {
        IDimensionInfo of = Towns.of(level);
        if (of == null) return from;
        ChunkPos found = ChunkPos.rangeClosed(from, LOOK / 2).filter(c -> Highway.hasHighway(new ChunkCoord(of.getType(), c.x, c.z), of, of.getProfile()) && TownQuery.get().isTown(level, c))
                .min(Comparator.comparingInt(c -> c.getChessboardDistance(from))).orElse(from);
        LOG.info("City scenes {}: a highway passes over a town at {}", seed, found);
        return found;
    }

    /** The height of the highway's underside, -1 without one. */
    private static int deck(IDimensionInfo of, ChunkPos chunk) {
        BuildingInfo info = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), chunk.x, chunk.z), of);
        int level = Math.max(info.getHighwayXLevel(), info.getHighwayZLevel());
        return level < 0 ? -1 : info.groundLevel + level * 6;
    }

    /** Eye height over what is really there, if that is a step or two higher than the town's level. */
    private static double streetTop(ServerLevel level, Vec3 eye) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(eye.x), Mth.floor(eye.z));
        return top + 1.62 < eye.y + 3 ? top + 1.62 : eye.y;
    }

    private static boolean road(IDimensionInfo of, ChunkPos from, int along, Direction way) {
        int x = from.x + along * way.getStepX(), z = from.z + along * way.getStepZ();
        return BuildingInfo.getChunkCharacteristics(new ChunkCoord(of.getType(), x, z), of).plannedRoadType != PlannedRoadType.NONE;
    }

    private static int ground(IDimensionInfo of, ChunkPos chunk) {
        return BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), chunk.x, chunk.z), of).getCityGroundLevel();
    }

    private static void next(Minecraft mc) {
        frames = 0;
        sceneTicks = 0;
        if (++index >= shots.size()) {
            leave(mc);
            return;
        }
        MinecraftServer server = mc.getSingleplayerServer();
        Shot shot = shots.get(index);
        server.execute(() -> put(server, shot));
    }

    private static void put(MinecraftServer server, Shot shot) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.getAbilities().mayfly = true;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(server.overworld(), shot.eye().x, shot.eye().y - player.getEyeHeight(), shot.eye().z, 0, 0);
        }
    }

    private static void leave(Minecraft mc) {
        mc.level.disconnect();
        mc.disconnect(new TitleScreen());
        stage = Stage.TITLE;
    }

    private static void lockCamera(Minecraft mc, Shot shot) {
        if (mc.player == null) return;
        Vec3 d = shot.look().subtract(shot.eye());
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        mc.player.setPos(shot.eye().x, shot.eye().y - mc.player.getEyeHeight(), shot.eye().z);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void createWorld(Minecraft mc) {
        String world;
        try {
            world = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "apoc-city-" + seed, "");
            Files.writeString(FMLPaths.CONFIGDIR.get().resolve(ApocCity.MODID + "-server.toml"), "towns = " + TOWNS + "\n");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot make a world in " + mc.getLevelSource().getBaseDir(), e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(world, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(seed, true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new TitleScreen());
    }
}
