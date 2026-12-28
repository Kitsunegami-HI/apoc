package dev.apoc.land.client.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.LandConfig;
import dev.apoc.land.look.Look;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.PowerLines;
import dev.apoc.land.place.Railway;
import dev.apoc.land.place.Track;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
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
 * ways out in the open, three where its trees are thickest, before one that fell, from a height over low ground, level from there and back up out of the low ground,
 * on two hillsides, and from the air; of a sea instead from a boat or from the ice, and from under it ({@link #sea}). {@code ./gradlew :apoc-land:runClient
 * -PlandScenes=<seed>[,...]}; the pictures are {@code <seed>-<look>-<shot>.png} in {@code -PlandOut=<dir>}. The log has how
 * much of the land each look is, how long its chunks took to make, what grows on one and how far one sees between it, and
 * how fast each picture is drawn. {@code -PlandTime=<ticks>[,...]}: the time of day, 5000 if not said; each picture at each,
 * and its name then ends with it; one with a t behind it: by the light of two torches before one; with an r: while the level crossing there rings. {@code -PlandPlain}: the game's own land, looked at from the same places. {@code
 * -PlandPlace=<id>[,...]}: places of the wild instead, with their leads; {@code <id>@<n>}: the nearest that has its template n;
 * {@code pylon}: a mast and its row; {@code rail_train}, {@code rail_halt}, {@code rail_crossing}, {@code rail_bridge}: a railway, there. {@code -PlandCount=<look>[,...]}: before the pictures, how many single things one sees at a
 * time in those ({@link LandCount}). {@code -PlandShots=<file>}: also from where that says, {@code {"<seed>": [{"name": "street",
 * "eye": [x, y, z], "look": [x, y, z]}]}}; under a place's id the same in its own plan's coordinates ({@code python -m
 * tools.structures.wild --shots}).
 */
@EventBusSubscriber(modid = ApocLand.MODID, value = Dist.CLIENT)
public final class LandScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String SEEDS = System.getProperty("apoc.land.scenes"), OUT = System.getProperty("apoc.land.out"), ONLY = System.getProperty("apoc.land.only"), WILD = System.getProperty("apoc.land.place"), SHOTS = System.getProperty("apoc.land.shots");
    private static final String[] TIMES = System.getProperty("apoc.land.time", "5000").split(",");
    private static final @Nullable String COUNT = System.getProperty("apoc.land.count");
    private static final boolean PLAIN = System.getProperty("apoc.land.plain") != null;
    /** How far round the spawn the land is counted, how far a look is searched for, and how fine, in blocks. */
    private static final int COUNTED = 4096, STEP = 32;
    /** Chunks each way that are made and timed; and that must have reached the client before a picture. */
    private static final int SQUARE = 6, SEEN = 7;
    /** The same of a sea, where nothing stands in the way: its bed shows through the water as far as it is there. */
    private static final int SEEN_AT_SEA = 12;
    private static final TagKey<Block> TREES = TagKey.create(Registries.BLOCK, ApocLand.id("trees"));
    private static final int SETTLE_FRAMES = 60, SCENE_TICKS = 60, WAIT_TICKS = 1200, TIMED_FRAMES = 200;

    private record Shot(String name, Vec3 eye, Vec3 look) {}

    /** @param wild a place of the wild; null for a look of the land, a mast, and where {@link #SHOTS} looks from */
    private record Place(String look, int x, int z, @Nullable Plan.Placed wild, @Nullable PowerLines.Mast mast, @Nullable Shot shot) {}

    private enum Stage { TITLE, LOADING, COUNTING, MAKING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static final Deque<Long> seeds = new ArrayDeque<>();
    private static long seed, timing;
    private static final Deque<Place> places = new ArrayDeque<>();
    /** Those to be counted in: where of each there is the most. */
    private static final Deque<Place> counted = new ArrayDeque<>();
    private static volatile boolean busy, atSea;
    private static Place place;
    private static volatile List<Shot> shots;
    private static int ticks, frames, index, time;
    private static long rung;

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
        Registry<Look> all = level.registryAccess().registryOrThrow(Look.KEY);
        all.entrySet().forEach(e -> looks.put(e.getKey().location().getPath(), e.getValue()));
        int n = 2 * COUNTED / STEP, sx = level.getSharedSpawnPos().getX() - COUNTED, sz = level.getSharedSpawnPos().getZ() - COUNTED, dry = 0;
        String[][] of = new String[n][n];
        Map<String, Integer> count = new TreeMap<>();
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) {
            Holder<Biome> biome = level.getNoiseBiome(sx + i * STEP >> 2, 20, sz + k * STEP >> 2);
            int x = sx + i * STEP, z = sz + k * STEP;
            of[i][k] = looks.values().stream().filter(l -> l.biomes().contains(biome)).map(l -> all.getKey(l.in(all, seed, x, z)).getPath()).findFirst().orElse("-" + biome.unwrapKey().orElseThrow().location().getPath());
            if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER)) continue;
            dry++;
            count.merge(of[i][k], 1, Integer::sum);
        }
        StringBuilder shares = new StringBuilder();
        int land = dry;
        count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(e -> shares.append(String.format(Locale.ROOT, " %s %.1f%%", e.getKey(), 100.0 * e.getValue() / land)));
        LOG.info("Land scenes {}: of the dry land within {} blocks:{}", seed, COUNTED, shares);
        places.clear();
        if (SHOTS != null) from(Path.of(SHOTS));
        if (WILD != null) for (String id : WILD.split(",")) if (id.equals("pylon")) mast(level); else if (id.startsWith("rail_")) rails(level, id); else nearest(level, id).ifPresentOrElse(p -> {
            LOG.info("Land scenes {}: {} at {}, turned {}, its leads {} long", seed, id, p.box().getCenter().atY(p.site().y()).toShortString(), p.site().frame().turn(), p.ways().stream().map(Track.Walked::length).toList());
            places.add(new Place(id.replace('@', '-'), p.box().getCenter().getX(), p.box().getCenter().getZ(), p, null, null));
        }, () -> LOG.warn("Land scenes {}: no {}", seed, id));
        for (String look : looks.keySet()) {
            boolean seen = COUNT != null && List.of(COUNT.split(",")).contains(look);
            if (!seen) if (ONLY != null ? !List.of(ONLY.split(",")).contains(look) : WILD != null || SHOTS != null || COUNT != null) continue;
            Place best = null;
            double least = Double.MAX_VALUE;
            for (int i = 2; i < n - 2; i++) for (int k = 2; k < n - 2; k++) {
                int same = 0;
                for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) if (of[i + a][k + b].equals(look)) same++;
                double away = Math.hypot(i - n / 2.0, k - n / 2.0) + (25 - same) * 6;
                if (of[i][k].equals(look) && away < least && (looks.get(look).biomes().size() > 0 || looks.get(look).land().isEmpty() || dry(level, sx + i * STEP, sz + k * STEP))) {
                    least = away;
                    best = new Place(look, sx + i * STEP, sz + k * STEP, null, null, null);
                }
            }
            if (best == null) LOG.info("Land scenes {}: no {} there", seed, look);
            else if (seen) counted.add(best);
            else places.add(best);
        }
    }

    /** The place of that name nearest to the spawn; with an @ behind it and a number, of those round it that have that template. */
    private static Optional<Plan.Placed> nearest(ServerLevel level, String name) {
        String[] id = name.split("@");
        Plan plan = Plan.of(level);
        BlockPos spawn = level.getSharedSpawnPos();
        Optional<Plan.Placed> any = plan.nearest(ApocLand.id(id[0]), spawn, 3 * COUNTED);
        if (id.length == 1 || any.isEmpty()) return any;
        int cell = any.get().place().size().cell, far = COUNTED / cell, cx = Math.floorDiv(any.get().box().getCenter().getX(), cell), cz = Math.floorDiv(any.get().box().getCenter().getZ(), cell);
        Plan.Placed best = null;
        for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) {
            Plan.Placed its = plan.in(any.get().place().size(), cx + x, cz + z).filter(p -> p.id().equals(any.get().id()) && p.drawn()[0] == Integer.parseInt(id[1])).orElse(null);
            if (its != null && (best == null || its.box().getCenter().distSqr(spawn) < best.box().getCenter().distSqr(spawn))) best = its;
        }
        return Optional.ofNullable(best);
    }

    /** Whether there is no water near there: a small look, as a grove, may be all shore. */
    private static boolean dry(ServerLevel level, int x, int z) {
        for (int dx = -STEP; dx <= STEP; dx += STEP) for (int dz = -STEP; dz <= STEP; dz += STEP)
            if (level.getChunkSource().getGenerator().getBaseHeight(x + dx, z + dz, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState()) <= level.getSeaLevel()) return false;
        return true;
    }

    /** The pictures a file asks for of this seed: each where nobody else looks from. */
    private static void from(Path file) {
        for (Shot one : asked(file, String.valueOf(seed))) places.add(new Place("shot", Mth.floor(one.eye().x), Mth.floor(one.eye().z), null, null, one));
    }

    private static List<Shot> asked(Path file, String of) {
        try {
            JsonElement all = JsonParser.parseString(Files.readString(file)).getAsJsonObject().get(of);
            List<Shot> list = new ArrayList<>();
            if (all != null) for (JsonElement e : all.getAsJsonArray()) {
                JsonObject one = e.getAsJsonObject();
                list.add(new Shot(one.get("name").getAsString(), vec(one.getAsJsonArray("eye")), vec(one.getAsJsonArray("look"))));
            }
            return list;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Vec3 vec(JsonArray at) {
        return new Vec3(at.get(0).getAsDouble(), at.get(1).getAsDouble(), at.get(2).getAsDouble());
    }

    /** The nearest section of a railway that has a train, a halt, a road or a bridge: from beside it, along it, and what is in it. */
    private static void rails(ServerLevel level, String what) {
        BlockPos spawn = level.getSharedSpawnPos();
        Railway.of(level).nearest(spawn, 3 * COUNTED, s -> switch (what) {
            case "rail_train" -> s.hasTrain() && s.kind() == Railway.Kind.PLAIN;
            case "rail_halt" -> s.kind() == Railway.Kind.HALT;
            case "rail_crossing" -> s.kind() == Railway.Kind.CROSSING;
            default -> s.bridged(s.box().minX() + Railway.SECTION / 2);
        }).ifPresentOrElse(s -> {
            int m = s.hasTrain() ? s.train() : s.kind() == Railway.Kind.PLAIN ? s.box().minX() + Railway.SECTION / 2 : s.middle(), y = s.height(m) + 1, side = Railway.of(level).side(s.slot().row()).getStepZ();
            LOG.info("Land scenes {}: {} at {} {} {}, platforms to {}", seed, what, m, y, s.line(), side);
            Vec3 at = new Vec3(m, y, s.line() + 0.5);
            List<Shot> list = new ArrayList<>(List.of(new Shot("beside", at.add(-16, 7, 15 * side), at.add(0, 1.6, 0)), new Shot("other", at.add(17, 4.2, -9 * side), at.add(-4, 1.8, 0)),
                    new Shot("along", at.add(-26, 2.6, 0.4), at.add(0, 1.4, 0)), new Shot("above", at.add(-34, 26, 30 * side), at)));
            // In at the open door, and through it from one end.
            int front = side > 0 ? 1 : -1;
            if (s.hasTrain()) list.addAll(List.of(new Shot("door", at.add(5 * front, 2.4, 6 * side), at.add(5 * front, 2.2, 0)), new Shot("inside", at.add(5.5 * front, 2.95, 0), at.add(-4 * front, 2.5, 0)), new Shot("seats", at.add(0.5 * front, 2.95, 0.3), at.add(-3 * front, 2.2, -0.9 * side))));
            if (s.kind() == Railway.Kind.HALT) list.addAll(List.of(new Shot("platform", at.add(-9, 2.6, 3 * side), at.add(2, 2, 4 * side)), new Shot("board", at.add(3, 2.7, -1.6 * side), at.add(3.4, 2.2, 4 * side))));
            if (s.kind() == Railway.Kind.CROSSING) list.add(new Shot("road", at.add(0.5, 2.8, 17 * side), at.add(0, 1.8, 0)));
            for (Shot one : list) places.add(new Place(what, Mth.floor(one.eye().x), Mth.floor(one.eye().z), null, null, one));
        }, () -> LOG.warn("Land scenes {}: no {}", seed, what));
    }

    /** The mast nearest to the spawn that begins three whole ones hung together, in open land if there are such. */
    private static void mast(ServerLevel level) {
        PowerLines lines = PowerLines.of(level);
        BlockPos spawn = level.getSharedSpawnPos();
        TagKey<Biome> open = TagKey.create(Registries.BIOME, ApocLand.id("open"));
        lines.near(new BoundingBox(spawn), COUNTED / 2).stream().filter(m -> m.state() == PowerLines.State.WHOLE && lines.next(m).filter(n -> n.state() == PowerLines.State.WHOLE).flatMap(lines::next).filter(n -> n.state() == PowerLines.State.WHOLE).isPresent())
                .min(Comparator.comparingDouble(m -> m.foot().distSqr(spawn) * (level.getNoiseBiome(m.foot().getX() >> 2, m.foot().getY() >> 2, m.foot().getZ() >> 2).is(open) ? 1 : 100))).ifPresentOrElse(m -> {
                    LOG.info("Land scenes {}: a mast at {}, its row goes {}, the next at {}", seed, m.foot().toShortString(), m.way(), lines.next(m).orElseThrow().foot().toShortString());
                    places.add(new Place("pylon", m.foot().getX(), m.foot().getZ(), null, m, null));
                }, () -> LOG.warn("Land scenes {}: no pylon", seed));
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
                    rung = -900;
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                stage = Stage.COUNTING;
            }
            case COUNTING -> {
                if (busy) return;
                if (counted.isEmpty()) {
                    go(mc);
                    return;
                }
                Place in = counted.remove();
                busy = true;
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> LandCount.count(server.overworld(), seed, in.look(), new BlockPos(in.x(), 0, in.z()),
                        (name, eye, look) -> places.add(new Place("thing", Mth.floor(eye.x), Mth.floor(eye.z), null, null, new Shot(name, eye, look))), () -> busy = false));
            }
            case MAKING -> {
                if (shots == null) return;
                lockCamera(mc, shots.getFirst());
                ChunkPos at = new ChunkPos(place.x() >> 4, place.z() >> 4);
                if (ticks < WAIT_TICKS && !ChunkPos.rangeClosed(at, atSea ? SEEN_AT_SEA : SEEN).allMatch(c -> mc.level.getChunkSource().hasChunk(c.x, c.z))) return;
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
        atSea = false;
        ticks = 0;
        time = 0;
        stage = Stage.MAKING;
        MinecraftServer server = mc.getSingleplayerServer();
        Place to = place;
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(hour());
            level.setWeatherParameters(12000, 0, false, false);
            ChunkPos at = new ChunkPos(to.x() >> 4, to.z() >> 4);
            long from = System.nanoTime();
            ChunkPos.rangeClosed(at, SQUARE).forEach(c -> level.getChunk(c.x, c.z));
            int made = (2 * SQUARE + 1) * (2 * SQUARE + 1);
            LOG.info(String.format(Locale.ROOT, "Land scenes %d: %s at %d, %d: %d chunks, %.1f ms each", seed, to.look(), to.x(), to.z(), made, (System.nanoTime() - from) / 1e6 / made));
            List<Shot> list = new ArrayList<>();
            if (to.wild() != null) {
                wild(level, to.wild(), list);
                watch(server, level, list.getFirst().eye());
                shots = list;
                return;
            }
            if (to.shot() != null) list.add(to.shot());
            if (to.mast() != null) masts(level, to.mast(), list);
            if (!list.isEmpty()) {
                watch(server, level, list.getFirst().eye());
                shots = list;
                return;
            }
            if (level.registryAccess().registryOrThrow(Look.KEY).getOptional(ApocLand.id(to.look())).filter(l -> l.land().isEmpty()).isPresent()) {
                sea(level, at, list);
                atSea = true;
                watch(server, level, list.getFirst().eye());
                shots = list;
                return;
            }
            measure(level, at, to.look());
            Vec3 eye = eye(level, to.x(), to.z()), among = among(level, to.x(), to.z()), fell = fallen(level, to.x(), to.z());
            Shot over = over(level, to.x(), to.z());
            for (int i = 0; i < 4; i++) list.add(new Shot(String.valueOf(i + 1), eye, eye.add(20 * Math.cos(0.4 + i * Math.PI / 2), 0.6, 20 * Math.sin(0.4 + i * Math.PI / 2))));
            if (among != null) for (int i = 0; i < 3; i++) list.add(new Shot("in" + (i + 1), among, among.add(20 * Math.cos(1.2 + i * Math.PI * 2 / 3), 3.2, 20 * Math.sin(1.2 + i * Math.PI * 2 / 3))));
            if (fell != null) list.add(new Shot("fallen", fell.add(5, 3.4, 5), fell));
            if (over != null) {
                list.add(over);
                Vec3 away = over.look().subtract(over.eye()).multiply(1, 0, 1).normalize();
                list.add(new Shot("ridge", over.eye(), over.eye().add(away.scale(20)).add(0, -2.4, 0)));
                int lowX = Mth.floor(over.look().x), lowZ = Mth.floor(over.look().z);
                Vec3 under = new Vec3(lowX + 0.5, level.getHeight(Heightmap.Types.WORLD_SURFACE, lowX, lowZ) + 1.62, lowZ + 0.5);
                list.add(new Shot("under", under, under.subtract(away.scale(20)).add(0, 1.5, 0)));
            }
            hills(level, to.x(), to.z(), list);
            list.add(new Shot("air", eye.add(-46, 42, -46), eye.add(10, -6, 10)));
            watch(server, level, eye);
            shots = list;
        });
    }

    /**
     * A sea, as one has it who sits in a boat there or stands on the ice: four ways, down at what is before his feet, at the highest thing in sight, and from the air; and from six and
     * from fourteen blocks under it, level and up. In the ice there is a hole of three by three before him, seen from both sides. The log has what the sea is covered with, and how light it is under that.
     */
    private static void sea(ServerLevel level, ChunkPos middle, List<Shot> list) {
        int top = level.getSeaLevel() - 1, all = 0, ice = 0, open = 0, berg = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockPos high = null, clear = null;
        for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - SQUARE + 1, middle.z - SQUARE + 1).getBlockAt(0, top, 0), new ChunkPos(middle.x + SQUARE - 1, middle.z + SQUARE - 1).getBlockAt(15, top, 15))) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) - 1;
            all++;
            if (y == top && level.getBlockState(p).is(Blocks.ICE)) ice++;
            else if (y == top && level.getBlockState(p).is(Blocks.WATER)) open++;
            else if (y > top && level.getBlockState(p).is(BlockTags.ICE)) berg++;
            if (high == null || y > high.getY()) high = new BlockPos(p.getX(), y, p.getZ());
        }
        // Where nothing is in the way for some blocks round, over the deepest water.
        int most = -1;
        for (int dx = -40; dx <= 40; dx += 4) for (int dz = -40; dz <= 40; dz += 4) {
            BlockPos here = new BlockPos(middle.getMiddleBlockX() + dx, top, middle.getMiddleBlockZ() + dz);
            if (BlockPos.betweenClosedStream(here.offset(-7, 0, -7), here.offset(7, 0, 7)).anyMatch(p -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) - 1 != top)) continue;
            int deep = 0;
            while (deep < 40 && !level.getFluidState(at.setWithOffset(here, 0, -deep - 1, 0)).isEmpty()) deep++;
            if (deep <= most) continue;
            most = deep;
            clear = here;
        }
        if (clear == null) clear = new BlockPos(middle.getMiddleBlockX(), top, middle.getMiddleBlockZ());
        boolean frozen = level.getBlockState(clear).is(Blocks.ICE);
        StringBuilder light = new StringBuilder();
        for (int deep = 0; deep <= most; deep++) light.append(' ').append(level.getBrightness(LightLayer.SKY, clear.below(deep)));
        LOG.info(String.format(Locale.ROOT, "Land scenes %d: %d columns, %.1f%% of thin ice, %.1f%% of icebergs, %.1f%% of open water, %d polar bears; at %s %d deep, the light of the sky from its top down:%s", seed, all, 100.0 * ice / all, 100.0 * berg / all, 100.0 * open / all, level.getEntitiesOfClass(PolarBear.class, new AABB(middle.getMiddleBlockPosition(top)).inflate(16 * SQUARE)).size(), clear.toShortString(), most, light));
        // In a boat the eye is 0.9 over the water.
        Vec3 eye = Vec3.atBottomCenterOf(clear).add(0, frozen ? 1 + 1.62 : 1.8, 0);
        for (int i = 0; i < 4; i++) list.add(new Shot(String.valueOf(i + 1), eye, eye.add(20 * Math.cos(0.4 + i * Math.PI / 2), 0.6, 20 * Math.sin(0.4 + i * Math.PI / 2))));
        list.add(new Shot("down", eye, eye.add(6, -5, 2)));
        list.add(new Shot("high", eye, Vec3.atCenterOf(high)));
        list.add(new Shot("air", eye.add(-46, 42, -46), eye.add(10, -6, 10)));
        Vec3 under = Vec3.atCenterOf(clear.below(6)), deep = Vec3.atCenterOf(clear.below(Math.min(14, Math.max(7, most - 1))));
        list.add(new Shot("under", under, under.add(20, 0.6, 8)));
        list.add(new Shot("up", under, under.add(8, 7, 3)));
        list.add(new Shot("deep", deep, deep.add(20, 0.6, 8)));
        list.add(new Shot("deepup", deep, deep.add(8, 9, 3)));
        if (!frozen) return;
        BlockPos hole = clear.offset(6, 0, 2);
        list.add(new Shot("hole", eye, Vec3.atCenterOf(hole)));
        list.add(new Shot("holeup", under, Vec3.atCenterOf(hole)));
    }

    private static void watch(MinecraftServer server, ServerLevel level, Vec3 eye) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(level, eye.x, eye.y - 1.62, eye.z, 0, 0);
        }
    }

    /** A place of the wild: what one is to see of it ({@code views}), each of its leads walked from the end to the door and seen from above, its first stair, and all of it from the air. */
    private static void wild(ServerLevel level, Plan.Placed placed, List<Shot> list) {
        for (int i = 0; i < placed.views().size(); i++) {
            Vec3 eye = placed.views().get(i).from();
            list.add(new Shot("view" + (i + 1), out(level, eye), placed.views().get(i).to()));
        }
        if (SHOTS != null) for (Shot one : asked(Path.of(SHOTS), placed.id().getPath())) {
            Vec3 eye = placed.site().frame().at(one.eye(), placed.site().y());
            list.add(new Shot(one.name(), out(level, eye), placed.site().frame().at(one.look(), placed.site().y())));
        }
        for (int i = 0; i < placed.ways().size(); i++) {
            List<Vec3> line = placed.ways().get(i).points();
            if (line.isEmpty()) continue;
            String name = "lead" + (i + 1) + "-";
            for (int s = line.size() - 1; s > 0; s -= 12) list.add(new Shot(name + s, line.get(s).add(0, 1 + 1.62, 0), line.get(Math.max(0, s - 9)).add(0, 1.4, 0)));
            int step = 1;
            while (step < line.size() && line.get(step).y == line.get(step - 1).y) step++;
            if (step < line.size()) {
                Vec3 low = line.get(line.get(step).y < line.get(step - 1).y ? Math.min(line.size() - 1, step + 4) : Math.max(0, step - 5));
                list.add(new Shot(name + "stair", low.add(0, 1 + 1.62, 0), line.get(step).add(0, 0.8, 0)));
            }
            Vec3 middle = line.get(line.size() / 2);
            list.add(new Shot(name + "air", middle.add(-10, 18, 14), middle));
        }
        Vec3 middle = Vec3.atCenterOf(placed.box().getCenter().atY(placed.site().y()));
        list.add(new Shot("air", placed.site().frame().at(new Vec3(placed.site().frame().wide() / 2.0 + 24, 26, placed.site().frame().deep() + 24), placed.site().y()), middle));
    }

    /** That eye, or if the ground is higher there than the place has it, so high over it; within a house it stays where it is. */
    private static Vec3 out(ServerLevel level, Vec3 eye) {
        return level.getBlockState(BlockPos.containing(eye)).blocksMotion() ? new Vec3(eye.x, Math.max(eye.y, ground(level, Mth.floor(eye.x), Mth.floor(eye.z)) + 1.62), eye.z) : eye;
    }

    /** A mast from its foot, along its row, and from far off beside it. */
    private static void masts(ServerLevel level, PowerLines.Mast mast, List<Shot> list) {
        Vec3 foot = Vec3.atBottomCenterOf(mast.foot()), way = Vec3.atLowerCornerOf(mast.way().getNormal()), side = Vec3.atLowerCornerOf(mast.way().getClockWise().getNormal());
        Vec3 near = foot.add(side.scale(20)), behind = foot.add(way.scale(-30)).add(side.scale(10)), off = foot.add(side.scale(60)).add(way.scale(20));
        Vec3 head = foot.with(Direction.Axis.Y, mast.head()), next = PowerLines.of(level).next(mast).map(m -> Vec3.atBottomCenterOf(m.foot()).with(Direction.Axis.Y, m.head())).orElse(head);
        list.add(new Shot("near", eye(level, Mth.floor(near.x), Mth.floor(near.z)), foot.lerp(head, 0.6)));
        list.add(new Shot("row", eye(level, Mth.floor(behind.x), Mth.floor(behind.z)), head.lerp(next, 0.4)));
        Vec3 three = foot.add(way.scale(-28)).add(side.scale(36));
        list.add(new Shot("three", eye(level, Mth.floor(three.x), Mth.floor(three.z)).add(0, 1, 0), next));
        list.add(new Shot("far", eye(level, Mth.floor(off.x), Mth.floor(off.z)), foot.lerp(next, 0.5).add(0, 8, 0)));
        list.add(new Shot("air", head.add(way.scale(-34)).add(side.scale(26)).add(0, 12, 0), head.lerp(next, 0.5)));
    }

    /** Where one stands with the open round them: of the places near there the one with the fewest trees in the way. */
    private static Vec3 eye(ServerLevel level, int x, int z) {
        Vec3 best = null;
        int least = Integer.MAX_VALUE;
        // Of a chunk that is not made yet no height is known.
        ChunkPos.rangeClosed(new ChunkPos(x - 28 >> 4, z - 28 >> 4), new ChunkPos(x + 28 >> 4, z + 28 >> 4)).forEach(c -> level.getChunk(c.x, c.z));
        for (int dx = -24; dx <= 24; dx += 3) for (int dz = -24; dz <= 24; dz += 3) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz), worse = level.getHeight(Heightmap.Types.WORLD_SURFACE, x + dx, z + dz) > y + 2 ? 20 : 0;
            for (int a = -4; a <= 4; a += 2) for (int b = -4; b <= 4; b += 2) worse += Math.min(4, Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx + a, z + dz + b) - y));
            if (!level.getFluidState(new BlockPos(x + dx, y - 1, z + dz)).isEmpty()) worse += 100;
            // Not in the middle of high grass.
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (!level.isEmptyBlock(new BlockPos(x + dx + a, y + 1, z + dz + b))) worse += a == 0 && b == 0 ? 60 : 6;
            if (worse >= least) continue;
            least = worse;
            best = new Vec3(x + dx + 0.5, y + 1.62, z + dz + 0.5);
        }
        return best;
    }

    /** The first block over the ground of a column, whatever tree stands on it. */
    static int ground(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        while (at.getY() > level.getMinBuildHeight() && (level.getBlockState(at).is(TREES) || !level.getBlockState(at).blocksMotion())) at.move(0, -1, 0);
        return at.getY() + 1;
    }

    /** Two hillsides near there that rise evenly, by blocks one high: each from its foot, along it, and from above its brow. */
    private static void hills(ServerLevel level, int x, int z, List<Shot> list) {
        List<Vec3> taken = new ArrayList<>();
        for (int n = 1; n <= 2; n++) {
            double most = 0;
            int[] best = null;
            for (int dx = -84; dx <= 84; dx += 6) for (int dz = -84; dz <= 84; dz += 6) for (int d = 0; d < 4; d++) {
                int sx = Direction.from2DDataValue(d).getStepX(), sz = Direction.from2DDataValue(d).getStepZ(), y = ground(level, x + dx, z + dz), last = y, steps = 0, off = 0;
                int hx = x + dx, hz = z + dz;
                if (taken.stream().anyMatch(t -> Math.hypot(t.x - hx, t.z - hz) < 40) || !level.getFluidState(new BlockPos(x + dx, y, z + dz)).isEmpty()) continue;
                for (int i = 1; i <= 24; i++) for (int side = -4; side <= 4; side += 4) {
                    int cx = x + dx + sx * i + sz * side, cz = z + dz + sz * i + sx * side, h = ground(level, cx, cz);
                    if (side == 0) {
                        if (h == last + 1) steps++;
                        else if (h != last) off += 3;
                        last = h;
                    }
                    if (level.getBlockState(new BlockPos(cx, h + 1, cz)).is(TREES)) off += 2;
                }
                double worth = Math.min(steps, 14) - off;
                if (worth <= most) continue;
                most = worth;
                best = new int[] {x + dx, y, z + dz, sx, sz, last};
            }
            if (best == null) return;
            Vec3 foot = new Vec3(best[0] + 0.5, best[1] + 1.62, best[2] + 0.5), up = new Vec3(best[3], 0, best[4]), along = new Vec3(best[4], 0, best[3]);
            taken.add(foot);
            LOG.info("Land scenes {}: hill {} from {}, {}, {} up to {}", seed, n, best[0], best[1], best[2], best[5]);
            list.add(new Shot("hill" + n + "a", foot.add(up.scale(-3)).add(0, 0.6, 0), foot.add(up.scale(12)).add(0, (best[5] - best[1]) / 2.0 - 0.8, 0)));
            Vec3 mid = new Vec3(best[0] + 0.5 + best[3] * 12, 0, best[2] + 0.5 + best[4] * 12).add(along.scale(-9));
            mid = new Vec3(mid.x, ground(level, (int) Math.floor(mid.x), (int) Math.floor(mid.z)) + 2.6, mid.z);
            list.add(new Shot("hill" + n + "b", mid, foot.add(up.scale(11)).add(along.scale(8)).add(0, (best[5] - best[1]) / 2.0 - 1.6, 0)));
            list.add(new Shot("hill" + n + "c", foot.add(up.scale(-6)).add(along.scale(-14)).add(0, 14, 0), foot.add(up.scale(14)).add(along.scale(4)).add(0, (best[5] - best[1]) / 2.0, 0)));
        }
    }

    /** Where most trunks stand round one within twelve blocks, with room to look between them; null where there are none. */
    private static @Nullable Vec3 among(ServerLevel level, int x, int z) {
        Vec3 best = null;
        int most = 2;
        for (int dx = -40; dx <= 40; dx += 4) for (int dz = -40; dz <= 40; dz += 4) {
            int y = ground(level, x + dx, z + dz), trunks = 0;
            if (!level.getFluidState(new BlockPos(x + dx, y, z + dz)).isEmpty()) continue;
            for (int a = -12; a <= 12; a++) for (int b = -12; b <= 12; b++) {
                BlockState there = level.getBlockState(new BlockPos(x + dx + a, y + 2, z + dz + b));
                boolean near = Math.abs(a) < 3 && Math.abs(b) < 3;
                if (there.is(BlockTags.LOGS)) trunks += near ? -20 : 1;
                else if (near && there.blocksMotion()) trunks -= 20;
            }
            if (trunks <= most) continue;
            most = trunks;
            best = new Vec3(x + dx + 0.5, y + 1.62, z + dz + 0.5);
        }
        return best;
    }

    /** Where a trunk lies with most of it and of its branches about; null if none does near there. */
    private static @Nullable Vec3 fallen(ServerLevel level, int x, int z) {
        Vec3 best = null;
        int most = 4;
        for (int dx = -60; dx <= 60; dx++) for (int dz = -60; dz <= 60; dz++) {
            BlockPos at = new BlockPos(x + dx, ground(level, x + dx, z + dz), z + dz);
            if (!lies(level.getBlockState(at))) continue;
            int all = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, 2, 3))) {
                BlockState there = level.getBlockState(p);
                if (lies(there)) all++;
                else if (there.is(TREES)) all += there.is(BlockTags.LOGS) || there.is(BlockTags.LEAVES) ? -3 : 1;
            }
            // From where it is looked at there is to be nothing in the way.
            if (all <= most || !level.isEmptyBlock(at.offset(5, 3, 5)) || !level.isEmptyBlock(at.offset(3, 2, 3)) || !level.isEmptyBlock(at.offset(4, 3, 4))) continue;
            most = all;
            best = at.getCenter();
        }
        return best;
    }

    /** From the height, with nothing in the way, that is furthest over the lowest ground one sees from it, 30 to 90 blocks off; null in flat land. */
    private static @Nullable Shot over(ServerLevel level, int x, int z) {
        Shot best = null;
        double most = 6;
        for (int dx = -72; dx <= 72; dx += 8) for (int dz = -72; dz <= 72; dz += 8) {
            double y = ground(level, x + dx, z + dz) + 2.6;
            for (int i = 0; i < 16; i++) for (int far = 30; far <= 90; far += 12) {
                double ax = Math.cos(i * Math.PI / 8), az = Math.sin(i * Math.PI / 8);
                int tx = (int) (x + dx + ax * far), tz = (int) (z + dz + az * far);
                if (Math.abs(tx - x) > 96 || Math.abs(tz - z) > 96) continue;
                double deep = y - ground(level, tx, tz) - far * 0.06;
                if (deep <= most) continue;
                boolean clear = true;
                for (int s = 2; s < far - 6 && clear; s += 2) {
                    int at = level.getHeight(s < 24 ? Heightmap.Types.MOTION_BLOCKING : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) (x + dx + ax * s), (int) (z + dz + az * s));
                    clear = at < y - (y - ground(level, tx, tz)) * s / far;
                }
                if (!clear) continue;
                most = deep;
                Vec3 eye = new Vec3(x + dx + 0.5, y, z + dz + 0.5);
                best = new Shot("over", eye, new Vec3(tx, Mth.lerp(0.45, ground(level, tx, tz), y), tz));
            }
        }
        return best;
    }

    private static boolean lies(BlockState state) {
        return state.is(TREES) && state.is(BlockTags.LOGS) && state.getOptionalValue(BlockStateProperties.AXIS).filter(Direction.Axis::isHorizontal).isPresent();
    }

    /** Logs what trees there are on a chunk, and how far one sees at eye height before a trunk, leaves or the land is in the way. */
    private static void measure(ServerLevel level, ChunkPos middle, String look) {
        int[] of = new int[3];
        ChunkPos.rangeClosed(middle, SQUARE).forEach(c -> {
            for (LevelChunkSection section : level.getChunk(c.x, c.z).getSections()) section.getStates().count((state, n) -> {
                if (state.is(TREES)) of[state.is(BlockTags.LEAVES) ? 0 : state.is(BlockTags.LOGS) ? 1 : 2] += n;
            });
        });
        double chunks = (2 * SQUARE + 1) * (2 * SQUARE + 1);
        List<Double> seen = new ArrayList<>();
        int[] by = new int[3];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -48; dx <= 48; dx += 6) for (int dz = -48; dz <= 48; dz += 6) {
            int x = middle.getMiddleBlockX() + dx, z = middle.getMiddleBlockZ() + dz;
            double y = ground(level, x, z) + 1.62;
            if (!level.getFluidState(at.set(x, y - 1, z)).isEmpty() || level.getBlockState(at).blocksMotion()) continue;
            for (int i = 0; i < 16; i++) {
                double far = 1, a = i * Math.PI / 8;
                for (; far < 64; far += 0.25) {
                    double px = x + 0.5 + far * Math.cos(a), pz = z + 0.5 + far * Math.sin(a);
                    BlockState there = level.getBlockState(at.set(px, y, pz));
                    // A trunk is thinner than its block; a branch hides nothing.
                    if (there.is(BlockTags.LOGS) ? Math.hypot(px - at.getX() - 0.5, pz - at.getZ() - 0.5) < 0.3 : there.blocksMotion() && (!there.is(TREES) || there.is(BlockTags.LEAVES))) {
                        if (far <= 40) by[there.is(BlockTags.LEAVES) ? 0 : there.is(BlockTags.LOGS) ? 1 : 2]++;
                        break;
                    }
                }
                seen.add(far);
            }
        }
        seen.sort(null);
        LOG.info(String.format(Locale.ROOT, "Land scenes %d: %s has %.0f leaves, %.1f of trunk and %.1f of branch a chunk; sight: %.0f blocks at the median, past 40 in %.0f%% of all directions, before that leaves are in the way in %.0f%%, a trunk in %.0f%%, the land in %.0f%%", seed, look, of[0] / chunks, of[1] / chunks, of[2] / chunks,
                seen.isEmpty() ? 0 : seen.get(seen.size() / 2), 100.0 * seen.stream().filter(s -> s > 40).count() / Math.max(1, seen.size()), 100.0 * by[0] / Math.max(1, seen.size()), 100.0 * by[1] / Math.max(1, seen.size()), 100.0 * by[2] / Math.max(1, seen.size())));
    }

    private static long hour() {
        return Long.parseLong(TIMES[time].replaceAll("[tr]", "").trim());
    }

    /** Two torches on the ground, three and eight blocks before one, a step aside. */
    private static void torches(ServerLevel level, Shot shot) {
        Vec3 on = shot.look().subtract(shot.eye()).multiply(1, 0, 1).normalize(), aside = new Vec3(-on.z, 0, on.x);
        for (int far : new int[] {3, 8}) {
            Vec3 at = shot.eye().add(on.scale(far)).add(aside.scale(far == 3 ? 1.6 : -2.2));
            BlockPos foot = BlockPos.containing(at.x, ground(level, Mth.floor(at.x), Mth.floor(at.z)), at.z);
            if (Math.abs(foot.getY() - shot.eye().y) < 6 && !level.getBlockState(foot).blocksMotion()) level.setBlock(foot, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static void next(Minecraft mc) {
        if (++index >= shots.size()) {
            if (++time >= TIMES.length) {
                go(mc);
                return;
            }
            // All of them once more, at the next hour.
            MinecraftServer server = mc.getSingleplayerServer();
            long hour = hour();
            server.execute(() -> server.overworld().setDayTime(hour));
            index = 0;
        }
        // Not before it is looked at: the other pictures are of the whole ice.
        if (place.shot() == null && place.wild() == null && shots.get(index).name().equals("hole")) {
            BlockPos hole = BlockPos.containing(shots.get(index).look());
            ServerLevel level = mc.getSingleplayerServer().overworld();
            level.getServer().execute(() -> BlockPos.betweenClosed(hole.offset(-1, 0, -1), hole.offset(1, 0, 1)).forEach(p -> level.setBlock(p, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL)));
        }
        if (TIMES[time].endsWith("t")) {
            Shot shot = shots.get(index);
            mc.getSingleplayerServer().execute(() -> torches(mc.getSingleplayerServer().overworld(), shot));
        }
        if (TIMES[time].endsWith("r")) {
            MinecraftServer server = mc.getSingleplayerServer();
            Vec3 at = shots.get(index).look();
            // It rings for as long as some pictures take: they show it from its first stroke on to what comes at last.
            server.execute(() -> {
                if (server.overworld().getGameTime() < rung + 640) return;
                rung = server.overworld().getGameTime();
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPosition(at).withSuppressedOutput(), "apoc_facility crossing ring whole");
            });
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
        // The deep bed of a sea comes long after its surface.
        if (++frames < SETTLE_FRAMES || ticks < (atSea && index == 0 && time == 0 ? 10 : 1) * SCENE_TICKS || !mc.levelRenderer.hasRenderedAllSections() && ticks < 6 * SCENE_TICKS) return;
        Path file = (OUT == null ? mc.gameDirectory.toPath().resolve("screenshots") : Path.of(OUT)).resolve(seed + "-" + place.look() + "-" + shots.get(index).name() + (TIMES.length > 1 ? "-" + TIMES[time] : "") + ".png");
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
