package dev.apoc.city.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.sun.management.OperatingSystemMXBean;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.TownProfile;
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
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.config.ProfileSetup;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.City;
import mcjty.lostcities.worldgen.lost.Highway;
import mcjty.lostcities.worldgen.lost.cityassets.CityStyle;
import mcjty.lostcities.worldgen.street.PlannedRoadType;
import net.minecraft.FileUtil;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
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
 * {@code -PcityFind=<part of a name>[,...]}: instead of the usual pictures those buildings and open lots nearest the town's
 * centre whose name has it ({@code shops_pachinko}, {@code playground}), each from over the way and from above.
 * {@code -PcityKind=station}: the nearest town of that kind that has some size. {@code -PcityWorld=standard}: the same towns
 * of what that world style of The Lost Cities has, to compare.
 */
@EventBusSubscriber(modid = ApocCity.MODID, value = Dist.CLIENT)
public final class CityScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String SEEDS = System.getProperty("apoc.city.scenes");
    private static final boolean TOWNS = Boolean.parseBoolean(System.getProperty("apoc.city.scenes.towns", "true"));
    private static final @Nullable String AT = System.getProperty("apoc.city.scenes.at"), OUT = System.getProperty("apoc.city.scenes.out"),
            LOOKS = System.getProperty("apoc.city.scenes.look"), KIND = System.getProperty("apoc.city.scenes.kind"), FIND = System.getProperty("apoc.city.scenes.find"), WORLD = System.getProperty("apoc.city.scenes.world");
    /** How far from the spawn a town is looked for, and how far round its centre chunks are made and timed, in chunks. */
    /** The least land, in chunks, a town asked for by its kind has: others are mostly sea. */
    private static final int LEAST = 100;
    private static final int LOOK = 160, SQUARE = 10, FAR = 18;
    /** How far round the centre must have reached the client before the first picture, and the most ticks waited for it. */
    private static final int SEEN = 14, WAIT_TICKS = 2400;
    private static final int SETTLE_FRAMES = 60, SCENE_TICKS = 80, STREETS = 10, LANES = 4, DECKS = 3;
    /** Frames timed after each picture, with nothing holding them back. */
    private static final int TIMED_FRAMES = 150;

    private record Shot(String name, Vec3 eye, Vec3 look) {}

    /** A place on a road to look along it from. */
    private record View(ChunkPos at, Direction way) {}

    private enum Stage { TITLE, LOADING, GENERATING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static final Deque<Long> seeds = new ArrayDeque<>();
    private static long seed;
    private static volatile ChunkPos centre;
    private static volatile String name;
    private static volatile List<Shot> shots;
    private static int ticks = 0, frames = 0, sceneTicks = 0, index = -1;
    private static long timing;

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
        List<TownQuery.Town> towns = TownQuery.get().towns(level, spawn, LOOK).stream().filter(t -> KIND == null || kind(level, t).equals(KIND) && its(level, t).count() >= LEAST).toList();
        LOG.info("City scenes {}: {} towns within {} chunks of the spawn at {}", seed, towns.size(), LOOK, level.getSharedSpawnPos().toShortString());
        for (TownQuery.Town t : towns.subList(0, Math.min(5, towns.size()))) {
            LOG.info("City scenes {}: {} ({}), {}, middle {}, radius {}", seed, t.name().getString(), t.id(), kind(level, t), t.middle(0).toShortString(), t.radius());
            LOG.info("City scenes {}: {} has {} chunks and {}", seed, t.id(), its(level, t).count(), its(level, t).flatMap(c -> TownQuery.get().building(level, c).filter(b -> b.corner().equals(c)).stream())
                    .collect(Collectors.groupingBy(b -> b.id().getPath(), TreeMap::new, Collectors.counting())));
        }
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
        IDimensionInfo of = Towns.of(level);
        plan(level, of);
        LOG.info("City scenes {}: lots side by side by the levels between them: {}", seed, ChunkPos.rangeClosed(centre, SQUARE).flatMap(c -> Stream.of(Direction.EAST, Direction.SOUTH).map(way -> new ChunkPos(c.x + way.getStepX(), c.z + way.getStepZ()))
                .filter(next -> TownQuery.get().isTown(level, c) && TownQuery.get().isTown(level, next)).map(next -> Math.abs(storey(of, c) - storey(of, next)))).collect(Collectors.groupingBy(i -> i, TreeMap::new, Collectors.counting())));
    }

    /** What each chunk round the centre is: {@code H} a house, {@code M} one of several lots, {@code # + -} a street by its width, {@code =} under a highway, {@code o} an open lot. */
    private static void plan(ServerLevel level, IDimensionInfo of) {
        for (int z = centre.z - SEEN; z <= centre.z + SEEN; z++) {
            StringBuilder row = new StringBuilder();
            for (int x = centre.x - SEEN; x <= centre.x + SEEN; x++) {
                ChunkPos c = new ChunkPos(x, z);
                int road = of.getStreetPlanner().getRoadType(x, z).ordinal();
                row.append(!TownQuery.get().isTown(level, c) ? ' ' : Highway.hasHighway(new ChunkCoord(of.getType(), x, z), of, of.getProfile()) ? '=' : road > 0 ? " -+#".charAt(road)
                        : TownQuery.get().building(level, c).map(b -> b.width() * b.depth() > 1 ? 'M' : 'H').orElse('o'));
            }
            LOG.info("City scenes {}: {} |{}|", seed, String.format(Locale.ROOT, "%5d", z), row);
        }
    }

    private static int storey(IDimensionInfo of, ChunkPos c) {
        return BuildingInfo.getCityLevel(new ChunkCoord(of.getType(), c.x, c.z), of);
    }

    /** What kind of town it is: its style's name, without the mod's. */
    private static String kind(ServerLevel level, TownQuery.Town town) {
        IDimensionInfo of = Towns.of(level);
        return of == null ? "" : City.getCityStyleForCityCenter(new ChunkCoord(of.getType(), town.centre().x, town.centre().z), of).replaceFirst(".*:", "");
    }

    /** The chunks of a town. */
    private static Stream<ChunkPos> its(ServerLevel level, TownQuery.Town town) {
        return ChunkPos.rangeClosed(town.centre(), town.radius() / 16 + 1).filter(c -> TownQuery.get().town(level, c).filter(t -> t.id().equals(town.id())).isPresent());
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
                    mc.options.enableVsync().set(false);
                    mc.options.framerateLimit().set(260);
                    mc.resizeDisplay();
                    seed = seeds.remove();
                    if (WORLD != null) {
                        LostCityProfile ours = ProfileSetup.STANDARD_PROFILES.get(TownProfile.NAME);
                        ours.setWorldStyle(WORLD);
                        ours.CITY_STYLE_THRESHOLD = -1;
                    }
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
        if (timing != 0) {
            if (++frames < TIMED_FRAMES) return;
            LOG.info(String.format(Locale.ROOT, "City scenes %d: %s at %.0f frames a second", seed, shots.get(index).name(), TIMED_FRAMES * 1e9 / (System.nanoTime() - timing)));
            timing = 0;
            next(mc);
            return;
        }
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENE_TICKS || !mc.levelRenderer.hasRenderedAllSections() && sceneTicks < 10 * SCENE_TICKS) return;
        if (FIND != null && sceneTicks < WAIT_TICKS && !ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(shots.get(index).look())), 3).allMatch(c -> mc.level.getChunkSource().hasChunk(c.x, c.z))) return;
        Path file = out(mc).resolve(seed + "-" + name + "-" + shots.get(index).name() + ".png");
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
            LOG.info("City scenes {}: {} from {}", seed, file.getFileName(), shots.get(index).eye());
        } catch (IOException e) {
            LOG.error("City scenes: cannot write {}", file, e);
        }
        timing = System.nanoTime();
        frames = 0;
    }

    private static Path out(Minecraft mc) {
        return OUT == null ? mc.gameDirectory.toPath().resolve("screenshots") : Path.of(OUT);
    }

    /** From above, from the air at an angle, then along the longest roads round the centre and a few lanes. */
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
        if (FIND != null && of != null) return found(level, of, centre);
        int ground = of == null ? level.getSeaLevel() : ground(of, centre);
        Vec3 middle = new Vec3(centre.getMiddleBlockX() + 0.5, ground, centre.getMiddleBlockZ() + 0.5);
        // First, so that what is waited for is what is round the middle.
        list.add(new Shot("above", middle.add(0, 260, 0.01), middle));
        list.add(new Shot("air", middle.add(-150, 110, 150), middle));
        if (of == null) return list;
        // Every place on a road that leads on for a while, then of them those farthest from all that were taken before.
        List<View> views = new ArrayList<>();
        ChunkPos.rangeClosed(centre, SQUARE - 1).forEach(c -> {
            for (Direction way : Direction.Plane.HORIZONTAL) if (IntStream.rangeClosed(0, 3).allMatch(i -> road(of, c, i, way))) views.add(new View(c, way));
        });
        LOG.info("City scenes {}: {} places to look along a road from", seed, views.size());
        List<View> taken = new ArrayList<>();
        while (taken.size() < STREETS && !views.isEmpty()) {
            View v = views.stream().max(Comparator.comparingInt((View o) -> taken.isEmpty() ? -o.at().distanceSquared(centre) : taken.stream().mapToInt(t -> t.at().distanceSquared(o.at()) + (t.way() == o.way() ? 0 : 3)).min().orElse(0))).orElseThrow();
            views.remove(v);
            Vec3 eye = standing(level, of, v);
            if (eye == null) continue;
            taken.add(v);
            LOG.info("City scenes {}: street{} in {}, {}", seed, taken.size(), City.getCityStyle(new ChunkCoord(of.getType(), v.at().x, v.at().z), of, of.getProfile()).getName(), v);
            list.add(new Shot("street" + taken.size(), eye, eye.add(Vec3.atLowerCornerOf(v.way().getNormal()).scale(20)).add(0, 1.5, 0)));
        }
        List<View> lanes = new ArrayList<>();
        ChunkPos.rangeClosed(centre, SQUARE - 1).filter(c -> lane(of, c)).forEach(c -> {
            for (Direction way : Direction.Plane.HORIZONTAL) if (IntStream.rangeClosed(0, 1).allMatch(i -> road(of, c, i, way) && lane(of, new ChunkPos(c.x + i * way.getStepX(), c.z + i * way.getStepZ())))) lanes.add(new View(c, way));
        });
        LOG.info("City scenes {}: {} places to look along a lane from", seed, lanes.size());
        for (int i = 0; i < LANES && i < lanes.size(); i++) {
            View v = lanes.get(i * lanes.size() / LANES);
            Vec3 eye = standing(level, of, v);
            if (eye != null) list.add(new Shot("lane" + (i + 1), eye, eye.add(Vec3.atLowerCornerOf(v.way().getNormal()).scale(20)).add(0, 1.5, 0)));
        }
        highways(level, of, centre, list);
        return list;
    }

    /** What {@code -PcityFind} asks for: over the way at eye height, and from above the road. */
    private static List<Shot> found(ServerLevel level, IDimensionInfo of, ChunkPos centre) {
        List<Shot> list = new ArrayList<>();
        List<ChunkPos> near = ChunkPos.rangeClosed(centre, FAR).sorted(Comparator.comparingInt(c -> c.distanceSquared(centre))).toList();
        for (String part : FIND.split(",")) {
            ChunkPos at = near.stream().filter(c -> called(level, of, c).contains(part)).findFirst().orElse(null);
            if (at == null) {
                LOG.info("City scenes {}: no {} within {} chunks", seed, part, FAR);
                continue;
            }
            TownQuery.Building house = TownQuery.get().building(level, at).orElse(new TownQuery.Building(ApocCity.id("lot"), at, 1, 1));
            Direction way = Direction.byName(house.id().getPath().substring(house.id().getPath().lastIndexOf('_') + 1));
            if (way == null) way = Direction.Plane.HORIZONTAL.stream().filter(d -> road(of, at, 1, d)).findFirst().orElse(Direction.SOUTH);
            Vec3 middle = new Vec3(house.corner().getMinBlockX() + 8 * house.width(), ground(of, at) + 1, house.corner().getMinBlockZ() + 8 * house.depth()), out = Vec3.atLowerCornerOf(way.getNormal());
            double front = 8.0 * (way.getAxis() == Direction.Axis.X ? house.width() : house.depth());
            Vec3 aside = Vec3.atLowerCornerOf(way.getClockWise().getNormal());
            LOG.info("City scenes {}: {} at {}, its front {}", seed, called(level, of, at), middle, way);
            boolean open = TownQuery.get().building(level, at).isEmpty();
            list.add(clearest(level, part + "-front", middle.add(out.scale(front - 1)).add(0, open ? 1 : 4, 0), out, aside, new double[] {12, 10, 14, 8, 6}, new double[] {2, -2, 5, -5, 8, -8}, new double[] {-2.4, -1.4, 3}, open ? 4 : 0));
            list.add(clearest(level, part + "-over", middle.add(0, open ? 0 : 3, 0), out, aside, new double[] {front + 8, front + 2, front + 14}, new double[] {9, -9, 3, -3, 14, -14}, new double[] {14, 9, 20, 5}, 0));
        }
        if (list.isEmpty()) list.add(new Shot("none", Vec3.atCenterOf(centre.getMiddleBlockPosition(200)), Vec3.atCenterOf(centre.getMiddleBlockPosition(64))));
        return list;
    }

    /** The view of {@code at} with least in its way, of those so far out from it, to a side and up. */
    private static Shot clearest(ServerLevel level, String name, Vec3 at, Vec3 out, Vec3 aside, double[] outs, double[] asides, double[] ups, double more) {
        Shot best = null;
        int least = Integer.MAX_VALUE;
        for (double up : ups) for (double o : outs) for (double a : asides) {
            Vec3 eye = at.add(out.scale(o)).add(aside.scale(a)).add(0, up + more, 0), way = at.subtract(eye);
            level.getChunk(BlockPos.containing(eye));
            int inTheWay = level.getBlockStates(AABB.ofSize(eye, 2, 1.4, 2)).allMatch(b -> b.isAir()) ? 0 : 50;
            // Not from inside another house.
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(eye.x), Mth.floor(eye.z)) > eye.y) inTheWay += 8;
            // A few rays, over the width of a front.
            for (int ray = -4; ray <= 4; ray += 2) for (double done = 0; done < 0.85; done += 0.5 / way.length()) {
                BlockPos p = BlockPos.containing(eye.add(way.add(aside.scale(ray)).scale(done)));
                if (level.getBlockState(p).blocksMotion()) inTheWay++;
            }
            if (inTheWay < least) {
                least = inTheWay;
                best = new Shot(name, eye, at);
            }
        }
        return best;
    }

    /** The name of the building or of the open lot there. */
    private static String called(ServerLevel level, IDimensionInfo of, ChunkPos c) {
        if (!TownQuery.get().isTown(level, c)) return "";
        return TownQuery.get().building(level, c).map(b -> b.id().getPath()).orElseGet(() -> {
            BuildingInfo info = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of);
            return info.plannedRoadType == PlannedRoadType.NONE && info.parkType != null ? info.parkType.getName() : "";
        });
    }

    /** Whether what runs there is a lane: the smallest of the roads, and where the style has no other the smaller ones. */
    private static boolean lane(IDimensionInfo of, ChunkPos c) {
        PlannedRoadType type = of.getStreetPlanner().getRoadType(c.x, c.z);
        CityStyle style = City.getCityStyle(new ChunkCoord(of.getType(), c.x, c.z), of, of.getProfile());
        return type == PlannedRoadType.TERTIARY || type == PlannedRoadType.SECONDARY && style.getStreetParts().straight().equals(style.getTertiaryStreetParts().straight());
    }

    /** The highway next to the centre: along its deck, and along the street under it, in a few places two chunks apart. */
    private static void highways(ServerLevel level, IDimensionInfo of, ChunkPos centre, List<Shot> list) {
        List<ChunkPos> decks = ChunkPos.rangeClosed(centre, SQUARE).filter(c -> TownQuery.get().isTown(level, c) && deck(of, c) >= 0).sorted(Comparator.comparingInt(c -> c.getChessboardDistance(centre))).toList();
        int n = 0;
        for (int i = 0; i < decks.size() && n < DECKS; i += 3) {
            ChunkPos c = decks.get(i);
            BuildingInfo info = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of);
            Vec3 way = info.getHighwayXLevel() >= 0 ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1), side = new Vec3(way.z, 0, way.x);
            Vec3 at = new Vec3(c.getMiddleBlockX() + 0.5, deck(of, c), c.getMiddleBlockZ() + 0.5);
            n++;
            list.add(new Shot("deck" + n, at.add(0, 2 + 1.62, 0), at.add(way.scale(20)).add(0, 2, 0)));
            // From a street that goes under it.
            for (int away = 1; away < 3; away++) {
                Direction out = side.x > 0 ? Direction.WEST : Direction.NORTH;
                View v = new View(new ChunkPos(c.x + away * out.getStepX(), c.z + away * out.getStepZ()), out.getOpposite());
                Vec3 eye = IntStream.rangeClosed(0, away).allMatch(a -> road(of, v.at(), a, v.way())) ? standing(level, of, v) : null;
                if (eye == null) continue;
                list.add(new Shot("under" + n + (away == 1 ? "" : "-far"), eye, eye.add(side.scale(20)).add(0, 3, 0)));
            }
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

    /** Eyes of one who stands on that road with nothing right before him, a little to one side if there is room; null if there is no such place. */
    @Nullable
    private static Vec3 standing(ServerLevel level, IDimensionInfo of, View v) {
        Vec3 way = Vec3.atLowerCornerOf(v.way().getNormal()), side = Vec3.atLowerCornerOf(v.way().getClockWise().getNormal());
        Vec3 middle = new Vec3(v.at().getMiddleBlockX() + 0.5, ground(of, v.at()) + 1, v.at().getMiddleBlockZ() + 0.5);
        for (double aside : new double[] {2, -2, 0, 3, -3, 5, -5}) for (double along : new double[] {0, -4, 4, -7, 7}) for (int up = 0; up < 2; up++) {
            Vec3 feet = middle.add(side.scale(aside)).add(way.scale(along)).add(0, up, 0);
            // Nothing but weeds round one: a car is hollow, and one can be inside it.
            if (Block.isShapeFullBlock(level.getBlockState(BlockPos.containing(feet).below()).getCollisionShape(level, BlockPos.containing(feet).below()))
                    && level.getBlockStates(new AABB(feet, feet.add(0, 1.9, 0)).inflate(1.4, 0, 1.4).expandTowards(way.scale(3))).allMatch(b -> b.isAir() || b.getPistonPushReaction() == PushReaction.DESTROY)) return feet.add(0, 1.62, 0);
        }
        return null;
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
