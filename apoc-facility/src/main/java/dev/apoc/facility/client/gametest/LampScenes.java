package dev.apoc.facility.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.light.FacilityLights;
import dev.apoc.facility.light.LampBlockEntity;
import dev.apoc.facility.military.MastPoleBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only: the lamps that light what is far from them (#264), with {@code -PfacilityScenes=lamps}. Pictures at
 * night of a light mast and of searchlights; then what they cost, twenty searchlights and ten masts at once (logged).
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class LampScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "lamps".equals(System.getProperty("apoc.facility.scenes"));
    private static final int GROUND = -60;
    /** Ticks from turning to a view until its picture. */
    private static final int SETTLE = 60;

    private record Shot(String name, long time, Vec3 eye, Vec3 at) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("mast", 18000, new Vec3(-26, GROUND + 11, -24), new Vec3(2, GROUND + 3, 2)),
            new Shot("mast_day", 6000, new Vec3(-26, GROUND + 11, -24), new Vec3(2, GROUND + 3, 2)),
            new Shot("mast_under", 18000, new Vec3(-9, GROUND + 1.6, -13), new Vec3(1, GROUND + 5, 1)),
            new Shot("mast_head", 18000, new Vec3(-4, GROUND + 9.5, -4), new Vec3(0.5, GROUND + 12.4, 0.5)),
            new Shot("mast_foot", 6000, new Vec3(-2.6, GROUND + 2.2, -3), new Vec3(0.5, GROUND + 1, 0.5)),
            new Shot("lens", 18000, new Vec3(102.2, GROUND + 9.9, -2.4), new Vec3(100.7, GROUND + 9, 0.5)),
            new Shot("tower", 18000, new Vec3(102, GROUND + 9, -26), new Vec3(120, GROUND + 3, 2)),
            new Shot("tower_behind", 18000, new Vec3(98, GROUND + 11.5, 1.6), new Vec3(122, GROUND + 5, 0.5)),
            new Shot("wall", 18000, new Vec3(108, GROUND + 6, 54), new Vec3(123, GROUND + 2, 40)),
            new Shot("into", 18000, new Vec3(119, GROUND + 1.6, 41.5), new Vec3(100, GROUND + 2.5, 40)),
            new Shot("off", 18000, new Vec3(102, GROUND + 9, -26), new Vec3(120, GROUND + 3, 2)));

    /** The measured yard: five by two masts, forty blocks apart, and two rows of ten searchlights. */
    private static final BlockPos YARD = new BlockPos(300, GROUND, 0);
    private static final List<BlockPos> MASTS = new ArrayList<>(), LIGHTS = new ArrayList<>();
    private static final int OFF_FROM = 160, ON_AT = 360, ON_FROM = 480, LOOKS_AT = 680, DONE_AT = 720;

    private enum Stage { TITLE, LOADING, SHOTS, YARD, DONE }

    private static Stage stage = Stage.TITLE;
    private static int t, shot = -1;
    private static final List<Long> offFrames = new ArrayList<>(), onFrames = new ArrayList<>();
    private static long lastFrame;
    private static volatile double offTick, onTick;
    private static volatile int litAfter = -1;
    private static boolean vsync;
    private static int cap;

    private LampScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        t++;
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1280, 720);
                    FacilityScenes.createFlatWorld(mc, "apoc-facility-lamps");
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
                    t = 0;
                    return;
                }
                if (t == 1) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.hideGui = true;
                    onServer(server -> build(server.overworld()));
                }
                if (t >= 60) {
                    stage = Stage.SHOTS;
                    turn(mc, 0);
                }
            }
            case SHOTS -> {
                look(mc, SHOTS.get(shot));
                if (t < SETTLE + (shot == 0 ? 100 : 0)) return;
                String name = "apoc-facility-lamps-" + SHOTS.get(shot).name() + ".png";
                if (SHOTS.get(shot).name().equals("tower")) tell(mc);
                Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-facility scene {}: {}", name, m.getString()));
                if (shot + 1 < SHOTS.size()) {
                    turn(mc, shot + 1);
                    return;
                }
                stage = Stage.YARD;
                t = 0;
                vsync = mc.options.enableVsync().get();
                cap = mc.options.framerateLimit().get();
                mc.options.enableVsync().set(false);
                mc.options.framerateLimit().set(260);
                onServer(server -> {
                    go(server, Vec3.atCenterOf(YARD.offset(80, 30, -30)), Vec3.atCenterOf(YARD.offset(80, 0, 30)));
                    yard(server.overworld());
                });
            }
            case YARD -> yardTick(mc);
            case DONE -> {
                if (t == 40) mc.stop();
            }
        }
    }

    /** What the client's world has where the tower's lamp shines: so that a dark picture can be told from a dark world. */
    private static void tell(Minecraft mc) {
        int points = 0, light = 0;
        for (BlockPos p : BlockPos.betweenClosed(115, GROUND, -12, 134, GROUND + 3, 12)) {
            if (mc.level.getBlockState(p).is(FacilityLights.LIGHT_POINT.get())) points++;
            light = Math.max(light, mc.level.getBrightness(LightLayer.BLOCK, p));
        }
        LOG.info("apoc-facility lamps: the client has {} points of light before the tower, light {} at most (15, or they are not lit)", points, light);
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED) return;
        if (stage == Stage.SHOTS) look(Minecraft.getInstance(), SHOTS.get(shot));
        long now = System.nanoTime();
        if (stage == Stage.YARD && lastFrame != 0) {
            if (t >= OFF_FROM && t < ON_AT) offFrames.add(now - lastFrame);
            else if (t >= ON_FROM && t < LOOKS_AT) onFrames.add(now - lastFrame);
        }
        lastFrame = now;
    }

    private static void turn(Minecraft mc, int to) {
        shot = to;
        t = 0;
        Shot s = SHOTS.get(to);
        onServer(server -> {
            server.overworld().setDayTime(s.time());
            go(server, s.eye(), s.at());
            if (s.name().equals("off")) for (BlockPos at : new BlockPos[] {new BlockPos(100, GROUND + 8, 0), new BlockPos(100, GROUND + 1, 40)}) set(server.overworld(), at, PowerState.OFF);
        });
    }

    private static void onServer(Consumer<MinecraftServer> action) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> action.accept(server));
    }

    private static float yaw(Vec3 way) {
        return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
    }

    private static float pitch(Vec3 way) {
        return (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
    }

    private static void go(MinecraftServer server, Vec3 eye, Vec3 at) {
        Vec3 way = at.subtract(eye);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.getAbilities().mayfly = p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(server.overworld(), eye.x, eye.y - p.getEyeHeight(), eye.z, yaw(way), pitch(way));
        }
    }

    private static void look(Minecraft mc, Shot s) {
        if (mc.player == null) return;
        Vec3 way = s.at().subtract(s.eye());
        mc.player.setPos(s.eye().x, s.eye().y - mc.player.getEyeHeight(), s.eye().z);
        mc.player.setYRot(yaw(way));
        mc.player.setXRot(pitch(way));
        mc.player.yRotO = yaw(way);
        mc.player.xRotO = pitch(way);
    }

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) level.setBlock(p, state, Block.UPDATE_ALL);
    }

    private static BlockState light(Block block, Direction facing, PowerState state) {
        return block.defaultBlockState().setValue(PowerStateBlock.FACING, facing).setValue(PowerState.STATE, state);
    }

    private static void set(ServerLevel level, BlockPos at, PowerState state) {
        BlockState was = level.getBlockState(at);
        if (was.hasProperty(PowerState.STATE)) level.setBlock(at, was.setValue(PowerState.STATE, state), Block.UPDATE_ALL);
    }

    private static void mast(ServerLevel level, BlockPos foot, int height, PowerState state) {
        for (int y = 0; y < height; y++) level.setBlock(foot.above(y), MilitaryBlocks.MAST_POLE.get().defaultBlockState().setValue(MastPoleBlock.FOOT, y == 0), Block.UPDATE_ALL);
        level.setBlock(foot.above(height), light(MilitaryBlocks.MAST_HEAD.get(), Direction.NORTH, state), Block.UPDATE_ALL);
    }

    private static void build(ServerLevel level) {
        level.setDayTime(18000);
        // A mast in a yard with a few things about, one of them high enough to throw a shadow.
        mast(level, new BlockPos(0, GROUND, 0), 12, PowerState.ON);
        fill(level, 8, GROUND, -5, 8, GROUND + 6, 5, Blocks.STONE_BRICKS.defaultBlockState());
        fill(level, -8, GROUND, 6, -5, GROUND + 1, 9, MilitaryBlocks.EQUIPMENT_CRATE.get().defaultBlockState());
        for (int x = -14; x <= 14; x += 2) level.setBlock(new BlockPos(x, GROUND, 18), MilitaryBlocks.JERSEY_BARRIER.get().defaultBlockState(), Block.UPDATE_ALL);

        // A watchtower, sandbags before its searchlight, over open ground.
        fill(level, 97, GROUND, -2, 100, GROUND + 7, 2, Blocks.STONE_BRICKS.defaultBlockState());
        for (int z = -2; z <= 2; z++) level.setBlock(new BlockPos(101, GROUND + 7, z), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        for (int z = -2; z <= 2; z++) level.setBlock(new BlockPos(101, GROUND + 8, z), MilitaryBlocks.SANDBAG.get().defaultBlockState()
                .setValue(dev.apoc.facility.military.SandbagBlock.FACING, Direction.EAST).setValue(dev.apoc.facility.military.SandbagBlock.LAYERS, 2), Block.UPDATE_ALL);
        level.setBlock(new BlockPos(100, GROUND + 8, 0), light(MilitaryBlocks.SEARCHLIGHT.get(), Direction.EAST, PowerState.ON), Block.UPDATE_ALL);

        // One low down, with a wall to shine on.
        level.setBlock(new BlockPos(100, GROUND, 40), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(new BlockPos(100, GROUND + 1, 40), light(MilitaryBlocks.SEARCHLIGHT.get(), Direction.EAST, PowerState.ON), Block.UPDATE_ALL);
        fill(level, 125, GROUND, 30, 125, GROUND + 9, 36, Blocks.STONE_BRICKS.defaultBlockState());
        fill(level, 140, GROUND, 30, 140, GROUND + 9, 50, Blocks.STONE_BRICKS.defaultBlockState());
        fill(level, 124, GROUND, 38, 124, GROUND + 4, 43, Blocks.WHITE_CONCRETE.defaultBlockState());
    }

    private static void yard(ServerLevel level) {
        for (int i = 0; i < 10; i++) {
            BlockPos foot = YARD.offset(40 * (i % 5), 0, 40 * (i / 5));
            mast(level, foot, 12, PowerState.OFF);
            MASTS.add(foot.above(12));
        }
        for (int i = 0; i < 20; i++) {
            BlockPos foot = YARD.offset(16 * (i % 10), 0, i < 10 ? -20 : 60);
            for (int y = 0; y < 8; y++) level.setBlock(foot.above(y), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(foot.above(8), light(MilitaryBlocks.SEARCHLIGHT.get(), i < 10 ? Direction.SOUTH : Direction.NORTH, PowerState.OFF), Block.UPDATE_ALL);
            LIGHTS.add(foot.above(8));
        }
    }

    private static String ms(double nanos) {
        return String.format("%.3f", nanos / 1e6);
    }

    private static void yardTick(Minecraft mc) {
        if (t == ON_AT - 1) onServer(server -> offTick = server.getAverageTickTimeNanos());
        if (t == ON_AT) onServer(LampScenes::switchOn);
        if (t > ON_AT && litAfter < 0 && t < ON_FROM) {
            int since = t - ON_AT;
            onServer(server -> {
                // Lit: the light at each point has got to the block under it.
                for (BlockPos at : points(server.overworld())) if (server.overworld().getBrightness(LightLayer.BLOCK, at.below()) < 14) return;
                if (litAfter < 0) litAfter = since;
            });
        }
        if (t == LOOKS_AT - 1) onServer(server -> onTick = server.getAverageTickTimeNanos());
        if (t == LOOKS_AT) onServer(LampScenes::lookAgain);
        if (t == DONE_AT - 10) {
            Screenshot.grab(mc.gameDirectory, "apoc-facility-lamps-yard.png", mc.getMainRenderTarget(), m -> {});
            onServer(server -> {
                long before = System.nanoTime();
                for (BlockPos at : MASTS) set(server.overworld(), at, PowerState.OFF);
                for (BlockPos at : LIGHTS) set(server.overworld(), at, PowerState.OFF);
                LOG.info("apoc-facility lamps: all thirty switched off in {} ms; points of light left: {}", ms(System.nanoTime() - before), points(server.overworld()).size());
            });
        }
        if (t == DONE_AT) {
            LOG.info("apoc-facility lamps: an average server tick {} ms with all off, {} ms with all on; lit {} ticks after; frames: off {}; on {}", ms(offTick),
                    ms(onTick), litAfter, stats(offFrames), stats(onFrames));
            mc.options.enableVsync().set(vsync);
            mc.options.framerateLimit().set(cap);
            mc.options.hideGui = false;
            stage = Stage.DONE;
            t = 0;
        }
    }

    private static List<BlockPos> points(ServerLevel level) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(YARD.offset(-40, 0, -60), YARD.offset(210, 12, 100))) {
            if (level.isLoaded(p) && level.getBlockState(p).is(FacilityLights.LIGHT_POINT.get())) out.add(p.immutable());
        }
        return out;
    }

    private static void switchOn(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long[] masts = new long[MASTS.size()], lights = new long[LIGHTS.size()];
        long all = System.nanoTime();
        for (int i = 0; i < masts.length; i++) {
            long from = System.nanoTime();
            set(level, MASTS.get(i), PowerState.ON);
            masts[i] = System.nanoTime() - from;
        }
        for (int i = 0; i < lights.length; i++) {
            long from = System.nanoTime();
            set(level, LIGHTS.get(i), PowerState.ON);
            lights[i] = System.nanoTime() - from;
        }
        all = System.nanoTime() - all;
        LOG.info("apoc-facility lamps: switched on {} masts ({} ms each, {} at most) and {} searchlights ({} ms each, {} at most), {} ms in all; {} points of light",
                masts.length, ms(mean(masts)), ms(max(masts)), lights.length, ms(mean(lights)), ms(max(lights)), ms(all), points(level).size());
    }

    /** What a look costs that finds nothing changed: what each lamp does every ten seconds. */
    private static void lookAgain(MinecraftServer server) {
        ServerLevel level = server.overworld();
        for (int pass = 0; pass < 2; pass++) { // the first one warms it up
            long masts = 0, lights = 0;
            int times = 100;
            for (int n = 0; n < times; n++) {
                long from = System.nanoTime();
                for (BlockPos at : MASTS) level.getBlockState(at).tick(level, at, level.random);
                long then = System.nanoTime();
                for (BlockPos at : LIGHTS) level.getBlockState(at).tick(level, at, level.random);
                masts += then - from;
                lights += System.nanoTime() - then;
            }
            double mast = masts / (double) times / MASTS.size(), light = lights / (double) times / LIGHTS.size();
            if (pass == 1) {
                LOG.info("apoc-facility lamps: a look again takes {} ms for a mast, {} ms for a searchlight; spread over ten seconds, all thirty {} ms a tick", ms(mast),
                        ms(light), String.format("%.4f", (mast * MASTS.size() + light * LIGHTS.size()) / 200 / 1e6));
            }
        }
        int points = 0;
        for (BlockPos at : MASTS) if (level.getBlockEntity(at) instanceof LampBlockEntity lamp) points += lamp.points();
        LOG.info("apoc-facility lamps: {} points a mast", points / MASTS.size());
    }

    private static double mean(long[] of) {
        double sum = 0;
        for (long v : of) sum += v;
        return sum / of.length;
    }

    private static long max(long[] of) {
        long most = 0;
        for (long v : of) most = Math.max(most, v);
        return most;
    }

    private static String stats(List<Long> frames) {
        if (frames.isEmpty()) return "none";
        List<Long> sorted = frames.stream().sorted().toList();
        double sum = 0;
        for (long v : sorted) sum += v;
        return sorted.size() + " at " + ms(sum / sorted.size()) + " ms, 99th percentile " + ms(sorted.get((int) (sorted.size() * 0.99)));
    }
}
