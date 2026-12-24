package dev.apoc.mobs.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.client.crow.FlockRenderer;
import dev.apoc.mobs.crow.Crow;
import dev.apoc.mobs.crow.CrowFlock;
import dev.apoc.mobs.crow.CrowSpawner;
import dev.apoc.mobs.crow.Crows;
import dev.apoc.mobs.crow.FlockPlaces;
import dev.apoc.mobs.crow.Perch;
import dev.apoc.mobs.crow.Perches;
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
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): crows where they live, for the eye. {@code ./gradlew :apoc-mobs:runClient
 * -PcrowScenes=<seed>}, with apoc-city, apoc-land and what those need in {@code run/mods}: in a fresh ordinary world it goes to the
 * nearest town and the nearest mountain shrine, puts crows on what they sit on there and takes them from the street, puts a flock over
 * each as its file says and takes that from twenty and eighty blocks off, by day, at dusk and as a shot goes off below. The pictures are
 * {@code <scene>-<n>.png} in {@code -PcrowOut=<dir>}; {@code -PcrowGo=town} or {@code shrine}: only there; {@code -PcrowOnly=<beginning>}: only those scenes. The log has what drawing the
 * flock took.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
public final class CrowScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String SEED = System.getProperty("apoc.mobs.crows"), OUT = System.getProperty("apoc.mobs.crows.out"), ONLY = System.getProperty("apoc.mobs.crows.only"), GO = System.getProperty("apoc.mobs.crows.go");
    /** Sixty pictures of one thing, a tenth of a second apart: only if asked for by name ({@code -PcrowOnly=film}). */
    private static final boolean FILM = ONLY != null && ONLY.startsWith("film");
    private static final long NOON = 4500;
    private static final int SQUARE = 7;

    /**
     * @param eye  where the camera is; {@code look} where it looks
     * @param fov  how wide, in degrees
     * @param seen whether crows see somebody there, or only a camera
     * @param time the time of day
     * @param first ticks from the setting up to the first picture
     * @param more ticks from it to each further one
     */
    private record Scene(String name, Vec3 eye, Vec3 look, int fov, boolean seen, long time, int first, int[] more, Consumer<ServerLevel> setup) {}

    /** A place to go to, and what to look for once its land is there. */
    private record Finder(String name, Function<ServerLevel, BlockPos> where, BiConsumer<ServerLevel, BlockPos> find) {}

    private enum Stage { TITLE, LOADING, GOING, FINDING, WAITING, TAKING, DONE }

    private static Stage stage = Stage.TITLE;
    private static final Deque<Finder> FINDERS = new ArrayDeque<>();
    private static final Deque<Scene> SCENES = new ArrayDeque<>();
    private static volatile boolean found;
    private static volatile @Nullable BlockPos there;
    private static Finder finder;
    private static @Nullable Scene scene;
    private static int ticks, taken;
    private static boolean due;

    private CrowScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (SEED == null) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1600, 900);
                    mc.options.guiScale().set(2);
                    mc.options.renderDistance().set(16);
                    mc.options.cloudStatus().set(CloudStatus.OFF);
                    mc.options.enableVsync().set(false);
                    mc.options.framerateLimit().set(120);
                    mc.resizeDisplay();
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ticks < 40) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                if (!"shrine".equals(GO)) FINDERS.add(new Finder("town", CrowScenes::whereTown, CrowScenes::town));
                if (!"town".equals(GO)) FINDERS.add(new Finder("shrine", CrowScenes::whereShrine, CrowScenes::shrine));
                next(mc);
            }
            case GOING -> {
                BlockPos at = there;
                if (at == null || ticks < 60 || ticks < 2400 && !ChunkPos.rangeClosed(new ChunkPos(at), SQUARE).allMatch(c -> mc.level.getChunkSource().hasChunk(c.x, c.z))) return;
                found = false;
                stage = Stage.FINDING;
                Finder f = finder;
                mc.getSingleplayerServer().execute(() -> {
                    try {
                        f.find.accept(mc.getSingleplayerServer().overworld(), at);
                    } catch (RuntimeException e) {
                        LOG.error("Crow scenes: nothing found", e);
                    }
                    if (ONLY != null) SCENES.removeIf(s -> !s.name.startsWith(ONLY));
                    found = true;
                });
            }
            case FINDING -> {
                if (found) next(mc);
            }
            case WAITING -> {
                ChunkPos at = new ChunkPos(BlockPos.containing(scene.eye));
                if (ticks < 1500 && !ChunkPos.rangeClosed(at, SQUARE).allMatch(c -> mc.level.getChunkSource().hasChunk(c.x, c.z)) || ticks < 100) return;
                if (ticks < 1500 && !mc.levelRenderer.hasRenderedAllSections()) return;
                Scene s = scene;
                mc.getSingleplayerServer().execute(() -> s.setup.accept(mc.getSingleplayerServer().overworld()));
                ticks = 0;
                taken = 0;
                FlockRenderer.nanos = FlockRenderer.birds = FlockRenderer.frames = 0;
                stage = Stage.TAKING;
            }
            case TAKING -> {
                if (taken > scene.more.length) {
                    if (FlockRenderer.frames > 0) LOG.info(String.format(Locale.ROOT, "Crow scenes: %s: a flock of %.1f birds drawn in %.3f ms a frame, over %d frames", scene.name,
                            (double) FlockRenderer.birds / FlockRenderer.frames, FlockRenderer.nanos / 1e6 / FlockRenderer.frames, FlockRenderer.frames));
                    next(mc);
                } else if (ticks >= scene.first + (taken == 0 ? 0 : scene.more[taken - 1])) {
                    due = true;
                }
            }
            default -> {}
        }
        if (scene != null && (stage == Stage.WAITING || stage == Stage.TAKING)) lockCamera(mc, scene);
    }

    private static void next(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        ticks = 0;
        scene = SCENES.poll();
        if (scene == null) {
            finder = FINDERS.poll();
            if (finder == null) {
                stage = Stage.DONE;
                LOG.info("Crow scenes done");
                mc.stop();
                return;
            }
            there = null;
            stage = Stage.GOING;
            Finder f = finder;
            server.execute(() -> {
                ServerLevel level = server.overworld();
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                player.setGameMode(GameType.SPECTATOR);
                BlockPos at = f.where.apply(level);
                if (at == null) {
                    LOG.warn("Crow scenes: no {}", f.name);
                    at = player.blockPosition();
                }
                long from = System.nanoTime();
                ChunkPos.rangeClosed(new ChunkPos(at), SQUARE).forEach(c -> level.getChunk(c.x, c.z));
                LOG.info("Crow scenes: {} at {}, its land made in {} s", f.name, at.toShortString(), (System.nanoTime() - from) / 1000000000);
                player.teleportTo(level, at.getX() + 0.5, at.getY() + 60, at.getZ() + 0.5, 0, 90);
                there = at;
            });
            return;
        }
        Scene s = scene;
        LOG.info("Crow scenes: {} from {} towards {}", s.name, s.eye, s.look);
        stage = Stage.WAITING;
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(s.time);
            level.setWeatherParameters(12000, 0, false, false);
            level.getEntitiesOfClass(Crow.class, new AABB(BlockPos.containing(s.eye)).inflate(200)).forEach(Crow::discard);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.setGameMode(s.seen ? GameType.CREATIVE : GameType.SPECTATOR);
                p.teleportTo(level, s.eye.x, s.eye.y - 1.62, s.eye.z, 0, 0);
            }
        });
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (SEED == null || stage != Stage.TAKING || !due) return;
        Minecraft mc = Minecraft.getInstance();
        due = false;
        Path file = (OUT == null ? mc.gameDirectory.toPath().resolve("screenshots") : Path.of(OUT)).resolve(scene.name + "-" + taken + ".png");
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
        } catch (IOException e) {
            LOG.error("Crow scenes: cannot write {}", file, e);
        }
        taken++;
    }

    private static void lockCamera(Minecraft mc, Scene s) {
        if (mc.player == null) return;
        if (mc.options.fov().get() != s.fov) mc.options.fov().set(s.fov);
        Vec3 d = s.look.subtract(s.eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90, pitch = (float) -(Mth.atan2(d.y, Math.hypot(d.x, d.z)) * Mth.RAD_TO_DEG);
        mc.player.getAbilities().flying = true;
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.setPos(s.eye.x, s.eye.y - mc.player.getEyeHeight(), s.eye.z);
        mc.player.xo = mc.player.xOld = mc.player.getX();
        mc.player.yo = mc.player.yOld = mc.player.getY();
        mc.player.zo = mc.player.zOld = mc.player.getZ();
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    // ---- where ------------------------------------------------------------------------------------------------------------------

    private static @Nullable BlockPos whereTown(ServerLevel level) {
        ResourceLocation rule = ApocMobs.id("town");
        float chance = FlockPlaces.LOADER.get(rule).orElseThrow().chance();
        List<TownQuery.Town> towns = TownQuery.get().towns(level, new ChunkPos(level.getSharedSpawnPos()), 128);
        List<TownQuery.Town> with = towns.stream().filter(t -> FlockPlaces.has(level, rule, t.centre(), chance)).toList();
        LOG.info("Crow scenes: {} towns within 128 chunks, {} of them with a flock", towns.size(), with.size());
        return with.isEmpty() ? null : FlockPlaces.heart(level, with.getFirst()).getMiddleBlockPosition(level.getSeaLevel());
    }

    private static void town(ServerLevel level, BlockPos middle) {
        List<Perch> perches = perches(level, middle, 70);
        LOG.info("Crow scenes: {} perches within 70 blocks of the middle, {} of them signs and the like", perches.size(), perches.stream().filter(Perch::liked).count());
        close(level, perches, "sign", id -> id.startsWith("blade_sign"), 1, 6.5, 30);
        close(level, perches, "board", id -> id.startsWith("shop_sign"), 1, 7, 30);
        close(level, perches, "wires", id -> id.equals("overhead_wires"), 3, 9, 34);
        close(level, perches, "pole", id -> id.startsWith("utility_pole"), 1, 9, 30);
        close(level, perches, "car", id -> id.startsWith("kei_"), 1, 6.5, 40);
        street(level, middle, perches);
        flock(level, "town", Vec3.atCenterOf(middle), true);
    }

    /** apoc-land knows where its places are; it is asked by its command. */
    private static @Nullable BlockPos whereShrine(ServerLevel level) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayers().getFirst();
        BlockPos before = player.blockPosition();
        level.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "apoc_land goto apoc_land:mountain_shrine");
        return player.blockPosition().equals(before) ? null : player.blockPosition();
    }

    private static void shrine(ServerLevel level, BlockPos front) {
        List<Perch> perches = perches(level, front, 60);
        LOG.info("Crow scenes: {} perches round the shrine, {} of them gates and the like", perches.size(), perches.stream().filter(Perch::liked).count());
        close(level, perches, "torii", id -> id.equals("torii"), 1, 8, 34);
        close(level, perches, "lantern", id -> id.startsWith("stone_lantern"), 1, 6, 30);
        flock(level, "shrine", Vec3.atCenterOf(front), false);
    }

    private static List<Perch> perches(ServerLevel level, BlockPos middle, int far) {
        List<Perch> out = new ArrayList<>();
        for (int dx = -far; dx <= far; dx++) for (int dz = -far; dz <= far; dz++) Perches.column(level, middle.getX() + dx, middle.getZ() + dz, out::add);
        return out;
    }

    /** So many crows beside each other on one kind of thing, looked at from the ground {@code off} blocks away. */
    private static void close(ServerLevel level, List<Perch> all, String name, Predicate<String> on, int many, double off, int fov) {
        List<Perch> these = all.stream().filter(p -> on.test(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p.block()).getBlock()).getPath())).toList();
        int shots = 0;
        for (Perch p : these) {
            List<Perch> group = new ArrayList<>(List.of(p));
            for (Perch q : these) {
                if (group.size() < many && q != p && Math.abs(q.foot().y - group.getLast().foot().y) < 0.4 && q.foot().distanceTo(group.getLast().foot()) < 1.5
                        && group.stream().allMatch(g -> g.foot().distanceTo(q.foot()) > 0.8)) group.add(q);
            }
            if (group.size() < many) continue;
            Vec3 at = group.get(group.size() / 2).foot(), eye = eye(level, at, off, off + 3, 1);
            if (eye == null) continue;
            SCENES.add(new Scene(name + (shots == 0 ? "" : shots + 1), eye, at.add(0, 0.2, 0), fov, true, NOON, 110, new int[] {25, 50, 75}, l -> group.forEach(g -> sit(l, g))));
            if (++shots == (name.equals("sign") ? 5 : 2)) return;
        }
        LOG.info("Crow scenes: {} of {} {} can be looked at", shots, these.size(), name);
    }

    private static void sit(ServerLevel level, Perch perch) {
        Crow crow = Crows.CROW.get().create(level);
        crow.sit(perch);
        level.addFreshEntity(crow);
    }

    /** Eye height over open ground, {@code least} to {@code most} blocks beside {@code at} with a clear sight of it; null if there is nowhere. */
    private static @Nullable Vec3 eye(ServerLevel level, Vec3 at, double least, double most, double under) {
        for (double off = least; off <= most; off += Math.max(1, (most - least) / 8)) for (int i = 0; i < 32; i++) {
            double angle = i * Mth.TWO_PI / 32 + 0.3, x = at.x + off * Math.cos(angle), z = at.z + off * Math.sin(angle);
            int bx = Mth.floor(x), bz = Mth.floor(z), y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            Vec3 eye = new Vec3(x, y + 1.62, z);
            boolean flat = true;
            for (Direction d : Direction.Plane.HORIZONTAL) flat &= Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx + 2 * d.getStepX(), bz + 2 * d.getStepZ()) - y) <= 1;
            if (!flat || eye.y > at.y - under || !level.getFluidState(BlockPos.containing(x, y - 0.5, z)).isEmpty()) continue;
            boolean open = true;
            for (int side = -2; side <= 2; side++) {
                Vec3 beside = new Vec3(-(at.z - z), 0, at.x - x).normalize().scale(side * 0.8);
                open &= level.clip(new ClipContext(eye, (side == 0 ? at : eye.lerp(at, 0.7)).add(beside).add(0, 0.3, 0), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
            }
            if (open) return eye;
        }
        return null;
    }

    /** Down a street with some of them over it; and as a shot goes off. */
    private static void street(ServerLevel level, BlockPos middle, List<Perch> perches) {
        Vec3 best = null;
        List<Perch> over = List.of();
        double yaw = 0;
        for (int i = 0; i < 600; i++) {
            int x = middle.getX() + level.random.nextInt(90) - 45, z = middle.getZ() + level.random.nextInt(90) - 45, y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (!BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(x, y - 1, z)).getBlock()).getPath().matches("road_.*|asphalt.*|sidewalk.*")) continue;
            Vec3 eye = new Vec3(x + 0.5, y + 1.62, z + 0.5);
            for (int way = 0; way < 4; way++) {
                Vec3 ahead = new Vec3(Math.cos(way * Mth.HALF_PI), 0, Math.sin(way * Mth.HALF_PI));
                // Down the street, not into a wall.
                if (level.clip(new ClipContext(eye, eye.add(ahead.scale(40)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS) continue;
                List<Perch> seen = new ArrayList<>();
                perches.stream().filter(Perch::liked).filter(p -> {
                    Vec3 to = p.foot().subtract(eye);
                    double far = to.length();
                    return far > 8 && far < 26 && to.y > 1 && to.normalize().dot(ahead) > 0.86;
                }).sorted(Comparator.comparingDouble(p -> p.foot().distanceToSqr(eye))).forEach(p -> {
                    if (seen.size() < 8 && seen.stream().allMatch(s -> s.foot().distanceTo(p.foot()) > (seen.size() % 3 == 1 ? 0.9 : 3))
                            && level.clip(new ClipContext(eye, p.foot().add(0, 0.3, 0), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS) seen.add(p);
                });
                if (seen.size() > over.size()) {
                    over = seen;
                    best = eye;
                    yaw = way * Mth.HALF_PI;
                }
            }
        }
        LOG.info("Crow scenes: a street with {} perches over it at {}", over.size(), best);
        if (best == null) return;
        List<Perch> on = over;
        Vec3 look = best.add(20 * Math.cos(yaw), 3.4, 20 * Math.sin(yaw)), from = best;
        SCENES.add(new Scene("street", best, look, 60, true, NOON, 110, new int[] {30}, l -> on.forEach(p -> sit(l, p))));
        SCENES.add(new Scene("shot", best, look, 60, true, NOON, 100, new int[] {6, 10, 14, 19, 25, 33}, l -> {
            on.forEach(p -> sit(l, p));
            LATER = l.getGameTime() + 96;
            SHOT = from;
        }));
        if (FILM) SCENES.add(new Scene("film-shot", best, look, 50, true, NOON, 100, IntStream.range(1, 60).map(i -> 2 * i).toArray(), l -> {
            on.forEach(p -> sit(l, p));
            LATER = l.getGameTime() + 120;
            SHOT = from;
        }));
        // And what comes by itself in two minutes, from the same place.
        SCENES.add(new Scene("comes", best, look, 70, true, NOON, 100, new int[] {30}, l -> {
            GameRules.BooleanValue comes = l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
            comes.set(true, l.getServer());
            int came = 0;
            Map<CrowSpawner.Why, Integer> why = new TreeMap<>();
            Map<String, Integer> animals = new TreeMap<>();
            l.getAllEntities().forEach(e -> {
                if (e.getType().getCategory() == MobCategory.CREATURE) animals.merge(e.getType().toShortString() + (e instanceof Mob m && (m.isPersistenceRequired() || m.requiresCustomPersistence()) ? " (stays)" : ""), 1, Integer::sum);
            });
            LOG.info("Crow scenes: animals about: {}", animals);
            for (int i = 0; i < 24; i++) {
                int now = CrowSpawner.attempt(l, l.players().getFirst(), l.random);
                came += now;
                if (now == 0) why.merge(CrowSpawner.why(), 1, Integer::sum);
            }
            comes.set(false, l.getServer());
            LOG.info("Crow scenes: in two minutes {} came (else: {}): {}", came, why, l.getEntitiesOfClass(Crow.class, new AABB(BlockPos.containing(from)).inflate(120)).stream()
                    .map(c -> c.way() + " at " + BlockPos.containing(c.position()).toShortString() + (c.perch() == null ? "" : " on " + BuiltInRegistries.BLOCK.getKey(l.getBlockState(c.perch().block()).getBlock()).getPath())).toList());
        }));
    }

    private static volatile long LATER = Long.MAX_VALUE;
    private static volatile Vec3 SHOT = Vec3.ZERO;

    @SubscribeEvent
    static void shot(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (SEED == null || event.getServer().overworld().getGameTime() < LATER) return;
        LATER = Long.MAX_VALUE;
        NoiseEvent.post(event.getServer().overworld(), SHOT, 64, ResourceLocation.fromNamespaceAndPath("apoc_raid", "gunshot"), null);
    }

    /** The flock over a place, as the world put it there or, if this one has none, as its file says; from near by and from further off. */
    private static void flock(ServerLevel level, String name, Vec3 about, boolean shot) {
        List<CrowFlock> there = level.getEntitiesOfClass(CrowFlock.class, new AABB(about, about).inflate(120, 400, 120));
        LOG.info("Crow scenes: over the {}: {}", name, there.stream().map(f -> f.blockPosition().toShortString() + " " + f.settings()).toList());
        CrowFlock flock = there.isEmpty() ? null : there.getFirst();
        if (flock == null) {
            FlockPlaces.Rule rule = FlockPlaces.LOADER.get(ApocMobs.id(name.equals("town") ? "town" : "mountain_shrine")).orElseThrow();
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(about.x), Mth.floor(about.z));
            flock = CrowFlock.place(level, new Vec3(about.x, y, about.z), rule.settings(), 77, true);
        }
        // Over the roofs by then.
        float height = Math.max(flock.settings().height(), 34);
        Vec3 ring = flock.position().add(0, height, 0);
        for (int off : new int[] {20, 80}) {
            Vec3 eye = eye(level, ring, off, off + 14, 8);
            LOG.info("Crow scenes: over the {} from {} blocks off: {}", name, off, eye);
            if (eye == null) continue;
            Vec3 look = off < 40 ? eye.lerp(ring, 0.9) : ring.add(0, -5, 0);
            SCENES.add(new Scene(name + "-flock-" + off, eye, look, 70, false, NOON, 160, new int[] {5, 10, 15, 20, 25, 30, 60, 120}, l -> {}));
            if (FILM && off == 20) SCENES.add(new Scene("film-" + name, eye, look, 60, false, NOON, 100, IntStream.range(1, 60).map(i -> 2 * i).toArray(), l -> {}));
            if (off == 80) {
                SCENES.add(new Scene(name + "-dusk", eye, look, 70, false, 12750, 60, new int[] {60, 120}, l -> {}));
                if (shot) SCENES.add(new Scene(name + "-burst", eye, look, 70, false, NOON, 100, new int[] {20, 50, 120, 300}, l -> {
                    LATER = l.getGameTime() + 100;
                    SHOT = ring.with(Direction.Axis.Y, l.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(ring.x), Mth.floor(ring.z)));
                }));
            }
        }
    }

    private static void createWorld(Minecraft mc) {
        String name;
        try {
            name = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "crow-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings("Crow scenes", GameType.SPECTATOR, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(Long.parseLong(SEED), true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), mc.screen);
    }
}
