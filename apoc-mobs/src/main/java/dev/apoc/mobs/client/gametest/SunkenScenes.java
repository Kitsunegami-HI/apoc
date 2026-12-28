package dev.apoc.mobs.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Finned;
import dev.apoc.mobs.entity.Held;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.WaterInfected;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the sunken in a real sea, with a real player, for the eye and for the numbers a test
 * player cannot give, whose client does not move him. {@code ./gradlew :apoc-mobs:runClient -PsunkenScenes=<seed>}, and
 * {@code -PsunkenOnly=<beginnings, commas between>} for some of them. In a fresh ordinary world it goes to a sea a dozen
 * blocks deep and to the nearest beach; pictures are {@code screenshots/sunken-<scene>-<tick>.png}; the log has how fast
 * somebody who is held goes down on his own client, and a boat he rows gets on. The finned and the looks by water are here too;
 * with apoc-facility in run/mods the ice in {@code ice} is its thin ice.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
public final class SunkenScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String SEED = System.getProperty("apoc.mobs.sunken"), ONLY = System.getProperty("apoc.mobs.sunken.only");
    private static final int SQUARE = 4;
    /** The water's top block is at 62. */
    private static final double TOP = 62.89;

    /** What the server does as a scene begins, what the client does in each of its ticks, and in which of those a picture is taken. */
    record Scene(String name, Vec3 where, long time, Consumer<ServerPlayer> setup, Consumer<Integer> each, int length, int... shots) {}

    private enum Stage { TITLE, LOADING, FINDING, WAITING, RUNNING, DONE }

    private static Stage stage = Stage.TITLE;
    private static final Deque<Scene> SCENES = new ArrayDeque<>();
    /** By name, on the bed, somewhere in each of some waters. */
    private static final Map<String, Vec3> wild = new LinkedHashMap<>();
    private static @Nullable Scene scene;
    private static int ticks;
    private static boolean due;
    private static volatile boolean ready;
    /** Of the client: where he, or his boat, was. */
    private static Vec3 was = Vec3.ZERO;

    private SunkenScenes() {}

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
                    mc.getWindow().setWindowed(1280, 720);
                    mc.options.renderDistance().set(8);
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
                stage = Stage.FINDING;
                mc.getSingleplayerServer().execute(() -> {
                    find(mc.getSingleplayerServer().overworld());
                    ready = true;
                });
            }
            case FINDING -> {
                if (ready) next(mc);
            }
            case WAITING -> {
                ChunkPos at = new ChunkPos(BlockPos.containing(scene.where));
                if (ticks < 1500 && (!ChunkPos.rangeClosed(at, SQUARE).allMatch(c -> mc.level.getChunkSource().hasChunk(c.x, c.z)) || !mc.levelRenderer.hasRenderedAllSections()) || ticks < 60) return;
                ready = false;
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    scene.setup.accept(server.getPlayerList().getPlayers().getFirst());
                    ready = true;
                });
                ticks = 0;
                stage = Stage.RUNNING;
            }
            case RUNNING -> {
                scene.each.accept(ticks);
                for (int shot : scene.shots) if (shot == ticks) due = true;
                if (ticks > scene.length) next(mc);
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!due || scene == null) return;
        due = false;
        Minecraft mc = Minecraft.getInstance();
        Path file = mc.gameDirectory.toPath().resolve("screenshots").resolve(String.format(Locale.ROOT, "sunken-%s-%03d.png", scene.name, ticks));
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
        } catch (IOException e) {
            LOG.error("Sunken scenes: no picture", e);
        }
    }

    private static void next(Minecraft mc) {
        for (var key : List.of(mc.options.keyUp, mc.options.keyJump, mc.options.keySprint)) key.setDown(false);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.fov().set(70);
        scene = SCENES.poll();
        ticks = 0;
        if (scene == null) {
            stage = Stage.DONE;
            LOG.info("Sunken scenes done");
            mc.stop();
            return;
        }
        LOG.info("Sunken scene {} at {}", scene.name, scene.where);
        MinecraftServer server = mc.getSingleplayerServer();
        Scene s = scene;
        server.execute(() -> {
            ServerLevel level = server.overworld();
            ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
            p.stopRiding();
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.setHealth(p.getMaxHealth());
            p.removeAllEffects();
            List<Entity> all = new ArrayList<>();
            level.getAllEntities().forEach(all::add);
            all.stream().filter(e -> e instanceof Mob || e instanceof Boat).forEach(Entity::discard);
            level.setDayTime(s.time);
            p.teleportTo(level, s.where.x, s.where.y, s.where.z, 0, 0);
        });
        stage = Stage.WAITING;
    }

    // --- the places

    private static void find(ServerLevel level) {
        BlockPos spawn = new BlockPos(0, 63, 0);
        BlockPos sea = null;
        var near = level.findClosestBiome3d(b -> b.is(BiomeTags.IS_OCEAN) && !b.is(BiomeTags.IS_DEEP_OCEAN), spawn, 6400, 32, 64);
        if (near == null) throw new IllegalStateException("no sea");
        // Open water, a dozen deep, over ground as level as can be.
        search:
        for (int ring = 0; ring < 120; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
                    BlockPos at = near.getFirst().offset(8 * x, 0, 8 * z);
                    if (!level.getBiome(at).is(BiomeTags.IS_OCEAN)) continue;
                    if (depth(level, at) >= 11 && depth(level, at) <= 14 && flat(level, at) && !kelp(level, at)) {
                        sea = at;
                        break search;
                    }
                }
            }
        }
        if (sea == null) throw new IllegalStateException("no sea of that depth");
        BlockPos beach = null;
        Direction out = Direction.EAST;
        var sand = level.findClosestBiome3d(b -> b.is(BiomeTags.IS_BEACH), sea, 6400, 16, 64);
        // A flat one, the water to one side of it.
        for (int ring = 0; sand != null && beach == null && ring < 160; ring++) {
            for (int x = -ring; x <= ring && beach == null; x++) {
                for (int z = -ring; z <= ring && beach == null; z += Math.abs(x) == ring ? 1 : Math.max(1, 2 * ring)) {
                    BlockPos at = sand.getFirst().offset(x, 0, z);
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        if (!beach(level, at, d)) continue;
                        beach = at.atY(63);
                        out = d;
                    }
                }
            }
        }
        // Where each of the looks belongs: four blocks of water or more, none too deep.
        BlockPos from = sea;
        Map<String, ResourceKey<Biome>> waters = new LinkedHashMap<>();
        waters.put("frozen", Biomes.FROZEN_OCEAN);
        waters.put("ocean", Biomes.OCEAN);
        waters.put("river", Biomes.RIVER);
        waters.put("lukewarm", Biomes.LUKEWARM_OCEAN);
        if (ONLY == null || ONLY.contains("wild")) waters.forEach((name, biome) -> {
            var found = level.findClosestBiome3d(b -> b.is(biome), from, 6400, 32, 64);
            for (int i = 0; found != null && i < 2000; i++) {
                BlockPos at = found.getFirst().offset((int) (Math.sin(i * 2.4) * Math.sqrt(i) * 3), 0, (int) (Math.cos(i * 2.4) * Math.sqrt(i) * 3));
                int deep = depth(level, at);
                if (deep < 4 || deep > 16 || !level.getBiome(at).is(biome) || !flat(level, at) || kelp(level, at)) continue;
                wild.put(name, Vec3.atBottomCenterOf(at.atY(62 - deep + 1)));
                break;
            }
        });
        LOG.info("Sunken scenes: a sea {} deep at {}, a beach at {}", depth(level, sea), sea, beach);
        scenes(level, sea.atY(62 - depth(level, sea) + 1), beach, out);
        if (ONLY != null) SCENES.removeIf(s -> Arrays.stream(ONLY.split(",")).noneMatch(s.name::startsWith));
    }

    private static int depth(ServerLevel level, BlockPos at) {
        // The level says nothing of a chunk that is not there.
        return 63 - 1 - level.getChunk(at).getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ());
    }

    private static boolean kelp(ServerLevel level, BlockPos at) {
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) if (level.getBlockState(at.offset(x, 0, z).atY(65 - depth(level, at))).is(Blocks.KELP_PLANT)) return true;
        return false;
    }

    private static boolean beach(ServerLevel level, BlockPos at, Direction out) {
        for (int in = 0; in <= 3; in++) {
            for (int along = -5; along <= 2; along++) {
                BlockPos p = at.relative(out, -in).relative(out.getClockWise(), along);
                int top = level.getChunk(p).getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) + 1;
                if (top > 64 || top < 63 || !level.getBlockState(p.atY(top - 1)).is(Blocks.SAND)) return false;
            }
        }
        return depth(level, at.relative(out, 3)) >= 1 && depth(level, at.relative(out, 7)) >= 3;
    }

    private static boolean flat(ServerLevel level, BlockPos at) {
        for (int x = -6; x <= 6; x += 3) for (int z = -6; z <= 6; z += 3) if (Math.abs(depth(level, at.offset(x, 0, z)) - depth(level, at)) > 1) return false;
        return true;
    }

    // --- the scenes

    /**
     * @param bed the first block of water over the bed, in the middle of it all
     * @param out which way the water is from the beach
     */
    private static void scenes(ServerLevel level, BlockPos bed, @Nullable BlockPos beach, Direction out) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 floor = Vec3.atBottomCenterOf(bed), top = new Vec3(floor.x, TOP, floor.z);
        // Five on the bed, by night and by day, from a boat over them and from beside them.
        for (long time : new long[] {15000, 6000}) {
            String when = time == 6000 ? "day" : "night";
            SCENES.add(new Scene("boat_" + when, top.add(0, 0, -16), time, p -> {
                five(p.serverLevel(), floor);
                Boat boat = boat(p.serverLevel(), top.add(0, 0, -16), -90);
                p.startRiding(boat, true);
            }, t -> {
                // Over the side: straight down he would look at her boards.
                look(mc, 0, 37);
                mc.options.fov().set(30);
            }, 100, 100));
            // Over them, from no boat: what there is to see at all.
            SCENES.add(new Scene("over_" + when, top.add(0, 1, -5), time, p -> five(p.serverLevel(), floor), t -> look(mc, 0, 66), 100, 100));
            SCENES.add(new Scene("bed_" + when, floor.add(0, 0.6, -5), time, p -> five(p.serverLevel(), floor), t -> look(mc, 0, 5), 100, 60, 100));
        }
        // The rise, seen from beside it, and from over the water where it comes up.
        int[] film = IntStream.rangeClosed(0, 32).map(i -> 20 + 3 * i).toArray();
        SCENES.add(new Scene("rise", new Vec3(floor.x, floor.y + 5.5, floor.z - 14), 6000, p -> asleep(p.serverLevel(), floor), t -> {
            look(mc, 0, 0);
            if (t == 20) noise(mc, top.add(0, -0.4, 0));
        }, 120, film));
        SCENES.add(new Scene("surface", top.add(0, 1, -4.5), 6000, p -> asleep(p.serverLevel(), floor), t -> {
            look(mc, 0, 32);
            if (t == 20) noise(mc, top.add(0, -0.4, 0));
        }, 120, film));
        // Held, he tries to swim up all the while.
        SCENES.add(new Scene("held", top.add(0, -1.5, 0), 6000, p -> {
            swims(p);
            for (int i = 0; i < 1; i++) awake(p.serverLevel(), top.add(1.2, -2.5, 0));
        }, t -> {
            look(mc, 45, 12);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.options.keyJump.setDown(true);
            measure(mc, t, 20);
        }, 140, 30, 60, 90, 120));
        SCENES.add(new Scene("eyes", top.add(0, -1.5, 0), 6000, p -> {
            swims(p);
            awake(p.serverLevel(), top.add(0, -2.5, 1.2));
        }, t -> look(mc, 0, 70), 90, 40, 80));
        // Rowed by somebody at the oars: alone, then held by one, by two, by three.
        SCENES.add(new Scene("rowing", top, 6000, p -> {
            p.setGameMode(GameType.SURVIVAL);
            p.startRiding(boat(p.serverLevel(), top, 0), true);
        }, t -> {
            look(mc, 40, 22);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.options.keyUp.setDown(true);
            // It catches nobody who rows on: put to her side.
            for (int i = 0; i < 3; i++) if (t == 100 + 100 * i) onServer(mc, p -> {
                p.setHealth(p.getMaxHealth());
                Entity boat = p.getVehicle();
                if (boat != null) awake(p.serverLevel(), boat.position().add(0, -1.3, 0).add(boat.getDeltaMovement()));
            });
            measure(mc, t, 20);
        }, 420, 90, 190, 290, 390));
        // Side by side: as it is anywhere, frozen, barnacled, weeded; on the bed, coming up, and of the finned asleep and swimming.
        String[] looks = {null, "frozen", "barnacled", "weeded"};
        SCENES.add(new Scene("looks_bed", floor.add(0, 0.4, -4.4), 6000, p -> {
            for (int i = 0; i < 4; i++) looks(asleep(p.serverLevel(), floor.add(2.4 - 1.6 * i, 0, 0)), looks[i], 180);
        }, t -> look(mc, 0, 4), 60, 60));
        SCENES.add(new Scene("looks_near", floor.add(0, 0.4, -3), 6000, p -> {
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1000, 0, false, false));
            for (int i = 0; i < 4; i++) looks(awake(p.serverLevel(), floor.add(1.8 - 1.2 * i, 0.4, 0)), looks[i], 180).setNoAi(true);
        }, t -> look(mc, 0, -8), 60, 60));
        SCENES.add(new Scene("looks_finned", floor.add(0, 2.2, -4.4), 6000, p -> {
            for (int i = 0; i < 4; i++) looks(finned(p.serverLevel(), floor.add(3 - 2 * i, 1.4, 0), 120), looks[i], 120).setNoAi(true);
        }, t -> look(mc, 0, 22), 60, 60));
        SCENES.add(new Scene("finned_sleeps", floor.add(-2.6, 1.6, -2.6), 6000, p -> finned(p.serverLevel(), floor.add(0, 1, 0), 100).fallDormant(), t -> look(mc, -45, 24), 80, 80));
        // The boxes it is struck by, level and leaning, from the side.
        for (int lean : new int[] {0, 40, -40}) {
            SCENES.add(new Scene("finned_boxes" + lean, floor.add(-1, 3.2, -3.6), 6000, p -> {
                Finned one = finned(p.serverLevel(), floor.add(0, 3.8, 0), 90);
                one.setNoAi(true);
            }, t -> {
                look(mc, 0, 4);
                // Of itself it comes level again.
                onServer(mc, p -> p.serverLevel().getEntitiesOfClass(Finned.class, new AABB(floor, floor).inflate(8)).forEach(one -> one.setXRot(lean)));
                mc.getEntityRenderDispatcher().setRenderHitBoxes(t < 80);
            }, 100, 70, 100));
        }
        // Round a noise, seen from over the middle of it; and one time it comes in, from the side: a film.
        SCENES.add(new Scene("finned_round", top.add(0, 9, 0.1), 6000, p -> finned(p.serverLevel(), top.add(-9, -2, -8), 0), t -> {
            look(mc, 0, 88);
            if (t % 60 == 10) noise(mc, top.add(0, -0.4, 0));
        }, 300, IntStream.rangeClosed(4, 15).map(i -> 20 * i).toArray()));
        int[] pass = IntStream.rangeClosed(20, 85).map(i -> 3 * i).toArray();
        SCENES.add(new Scene("finned_pass", top.add(-1, -4.2, -6.5), 6000, p -> {
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1000, 0, false, false));
            stands(p.serverLevel(), top.add(0, -1.9, 0), -90);
            finned(p.serverLevel(), top.add(0, -2, 9), 180);
        }, t -> {
            look(mc, 0, -6);
            if (t % 60 == 10) noise(mc, top.add(0, -0.9, 0));
        }, 255, pass));
        // What there is to see of that from over the water, before it comes.
        SCENES.add(new Scene("finned_line", top.add(-3, 3.6, -6), 6000, p -> {
            stands(p.serverLevel(), top.add(0, -1.5, 0), -90);
            finned(p.serverLevel(), top.add(0, -2, 9), 180);
        }, t -> {
            look(mc, 0, 32);
            if (t % 60 == 10) noise(mc, top.add(0, -0.9, 0));
        }, 255, pass));
        SCENES.add(new Scene("finned_boat", top.add(0, 0, 0), 6000, p -> {
            p.setGameMode(GameType.SURVIVAL);
            p.startRiding(boat(p.serverLevel(), top, 0), true);
            finned(p.serverLevel(), top.add(0, -2, 9), 0);
        }, t -> {
            look(mc, 0, 24);
            if (t % 60 == 10) noise(mc, top);
        }, 240, IntStream.rangeClosed(12, 60).map(i -> 4 * i).toArray()));
        ice(floor, top);
        wild.forEach((name, at) -> SCENES.add(new Scene("wild_" + name, at.add(0, 0.6, -5), 6000, p -> {
            for (int i = 0; i < 4; i++) {
                WaterInfected one = i == 3 ? finned(p.serverLevel(), at.add(-2.2, 2, 0.6), 150) : awake(p.serverLevel(), at.add(1.6 - 1.6 * i, 1, i % 2));
                one.finalizeSpawn(p.serverLevel(), p.serverLevel().getCurrentDifficultyAt(one.blockPosition()), MobSpawnType.NATURAL, null);
                float yaw = i == 3 ? 120 : 165 + 15 * i;
                one.setYRot(yaw);
                one.setYBodyRot(yaw);
                one.setYHeadRot(yaw);
                LOG.info("Sunken scenes: in {} a {} is {}", p.serverLevel().getBiome(one.blockPosition()).getRegisteredName(), one.getType().toShortString(), one.strainId());
            }
        }, t -> look(mc, 0, 6), 80, 80)));
        LurkerScenes.add(SCENES, floor, top);
        if (ONLY != null && ONLY.contains("horde")) WaterHordeScenes.add(SCENES, level, top, beach, out);
        if (beach == null) return;
        Vec3 sand = Vec3.atBottomCenterOf(beach), off = Vec3.atLowerCornerOf(out.getNormal());
        SCENES.add(new Scene("beach", sand.add(Vec3.atLowerCornerOf(out.getCounterClockWise().getNormal()).scale(5)).add(0, 1, 0), 6000, p -> awake(p.serverLevel(), sand.add(off.scale(6)).add(0, -2, 0)), t -> {
            look(mc, out.getClockWise().toYRot() - 12, 12);
            if (t % 60 == 10) noise(mc, sand.add(off.scale(-4)));
        }, 400, 40, 80, 120, 160, 200, 240, 280, 320, 360, 400));
        // Out of the water, near to, their hair down; and a finned on its way back.
        SCENES.add(new Scene("looks_beach", sand.add(off.scale(3.6)).add(0, 0.6, 0), 6000, p -> {
            Vec3 along = Vec3.atLowerCornerOf(out.getClockWise().getNormal());
            for (int i = 0; i < 4; i++) looks(awake(p.serverLevel(), sand.add(along.scale(1.4 * i - 2.1))), looks[i], out.toYRot() + (i == 0 ? 0 : 25)).setNoAi(true);
        }, t -> look(mc, out.getOpposite().toYRot(), 6), 60, 60));
        SCENES.add(new Scene("looks_back", sand.add(off.scale(-3.6)).add(0, 1.6, 0), 6000, p -> {
            Vec3 along = Vec3.atLowerCornerOf(out.getClockWise().getNormal());
            for (int i = 0; i < 4; i++) looks(awake(p.serverLevel(), sand.add(along.scale(1.4 * i - 2.1))), looks[i], out.toYRot() + 20).setNoAi(true);
        }, t -> look(mc, out.toYRot(), 8), 60, 60));
        SCENES.add(new Scene("finned_crawl", sand.add(Vec3.atLowerCornerOf(out.getCounterClockWise().getNormal()).scale(3.4)).add(0, 0.4, 0), 6000, p -> finned(p.serverLevel(), sand.add(off.scale(-2)).add(0, 1, 0), out.toYRot()),
                t -> look(mc, out.getClockWise().toYRot(), 24), 200, 20, 60, 100, 140, 180));
    }

    /** A floe over the sea, thin in its middle: he walks across it, and a frozen one is under it. */
    private static void ice(Vec3 floor, Vec3 top) {
        Minecraft mc = Minecraft.getInstance();
        Block thin = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("apoc_facility:thin_ice")).orElse(Blocks.FROSTED_ICE);
        BlockPos middle = BlockPos.containing(top.x, 62, top.z);
        for (String name : List.of("ice_walks", "ice_creeps")) {
            boolean creeps = name.endsWith("creeps");
            SCENES.add(new Scene(name, top.add(-10, 0.2, 0), 6000, p -> {
                for (BlockPos at : BlockPos.betweenClosed(middle.offset(-12, 0, -8), middle.offset(12, 0, 8))) p.serverLevel().setBlockAndUpdate(at, (Math.abs(at.getX() - middle.getX()) < 6 ? thin : Blocks.PACKED_ICE).defaultBlockState());
                p.setGameMode(GameType.SURVIVAL);
                p.getAbilities().flying = false;
                p.onUpdateAbilities();
                looks(awake(p.serverLevel(), top.add(-5, -3, 0.5)), "frozen", 90);
            }, t -> {
                look(mc, -90, 24);
                mc.options.setCameraType(creeps ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
                mc.options.keyShift.setDown(creeps);
                mc.options.keyUp.setDown(t > 30);
                if (t % 20 == 0) LOG.info(String.format(Locale.ROOT, "Sunken scenes: %s tick %d: he is at %.1f %.1f, health %.1f", name, t, mc.player.getX() - top.x, mc.player.getY(), mc.player.getHealth()));
            }, 160, IntStream.rangeClosed(8, 40).map(i -> 4 * i).toArray()));
        }
        SCENES.add(new Scene("thaws", top, 6000, p -> {
            for (BlockPos at : BlockPos.betweenClosed(middle.offset(-12, 0, -8), middle.offset(12, 0, 8))) p.serverLevel().setBlockAndUpdate(at, Blocks.WATER.defaultBlockState());
        }, t -> mc.options.keyShift.setDown(false), 5));
    }

    static void look(Minecraft mc, float yaw, float pitch) {
        if (mc.player == null) return;
        mc.player.setYRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setXRot(pitch);
        mc.player.xRotO = pitch;
        mc.player.setYHeadRot(yaw);
    }

    /** How fast he goes, or what he sits in, on his own client, over the last {@code over} ticks; and who holds him by its own count. */
    static void measure(Minecraft mc, int t, int over) {
        if (t % over != 0 || mc.player == null) return;
        Entity what = mc.player.getVehicle() != null ? mc.player.getVehicle() : mc.player;
        Vec3 by = what.position().subtract(was).scale(20.0 / over);
        LOG.info(String.format(Locale.ROOT, "Sunken scenes: %s tick %d: %d hold %s, which goes %.2f across and %.2f up a second, health %.1f, air %d", scene.name, t, WaterInfected.holders(what), what.getType().toShortString(),
                by.horizontalDistance(), by.y, mc.player.getHealth(), mc.player.getAirSupply()));
        was = what.position();
        onServer(mc, p -> {
            Entity there = p.getVehicle() != null ? p.getVehicle() : p;
            LOG.info(String.format(Locale.ROOT, "Sunken scenes: the server has %s at %.2f %.2f %.2f, %d hold it", there.getType().toShortString(), there.getX(), there.getY(), there.getZ(), Held.holders(there)));
        });
    }

    static void onServer(Minecraft mc, Consumer<ServerPlayer> what) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> what.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    static void noise(Minecraft mc, Vec3 at) {
        onServer(mc, p -> NoiseEvent.post(p.serverLevel(), at, 40, ApocMobs.id("scenes"), null));
    }

    static void swims(ServerPlayer p) {
        p.setGameMode(GameType.SURVIVAL);
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
    }

    static Boat boat(ServerLevel level, Vec3 at, float yaw) {
        Boat boat = new Boat(level, at.x, at.y - 0.3, at.z);
        boat.setYRot(yaw);
        level.addFreshEntity(boat);
        return boat;
    }

    private static void five(ServerLevel level, Vec3 floor) {
        double[][] at = {{0, 0}, {1.9, 0.7}, {-1.7, 1.2}, {0.6, 2.3}, {-0.9, -1.5}};
        for (int i = 0; i < 5; i++) asleep(level, floor.add(at[i][0], 0, at[i][1])).setYRot(140 + 47 * i);
        for (WaterInfected one : level.getEntitiesOfClass(WaterInfected.class, new AABB(floor, floor).inflate(6))) {
            one.setYBodyRot(one.getYRot());
            one.setYHeadRot(one.getYRot());
        }
    }

    private static WaterInfected asleep(ServerLevel level, Vec3 at) {
        WaterInfected one = awake(level, at.add(0, 1, 0));
        one.fallDormant();
        one.setYRot(150);
        one.setYBodyRot(150);
        one.setYHeadRot(150);
        return one;
    }

    private static Finned finned(ServerLevel level, Vec3 at, float yaw) {
        Finned one = (Finned) InfectedTypes.FINNED.get().create(level);
        one.moveTo(at.x, at.y, at.z, yaw, 0);
        one.setYBodyRot(yaw);
        one.setYHeadRot(yaw);
        one.setPersistenceRequired();
        level.addFreshEntity(one);
        return one;
    }

    /** Has {@code one} as {@code strain} makes it (null: the common one), facing {@code yaw}. */
    private static WaterInfected looks(WaterInfected one, @Nullable String strain, float yaw) {
        one.draw(0, true);
        one.takeAfter(strain == null ? null : ApocMobs.id(strain));
        one.setYRot(yaw);
        one.setYBodyRot(yaw);
        one.setYHeadRot(yaw);
        return one;
    }

    /** Somebody in the water, who stays there. */
    private static void stands(ServerLevel level, Vec3 at, float yaw) {
        Villager one = EntityType.VILLAGER.create(level);
        one.moveTo(at.x, at.y, at.z, yaw, 0);
        one.setYHeadRot(yaw);
        one.setNoAi(true);
        one.setNoGravity(true);
        one.setPersistenceRequired();
        level.addFreshEntity(one);
    }

    private static WaterInfected awake(ServerLevel level, Vec3 at) {
        WaterInfected one = (WaterInfected) InfectedTypes.SUNKEN.get().create(level);
        one.moveTo(at.x, at.y, at.z, 150, 0);
        one.setPersistenceRequired();
        level.addFreshEntity(one);
        return one;
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-sunken-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(Long.parseLong(SEED), false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new TitleScreen());
    }
}
