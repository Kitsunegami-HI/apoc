package dev.apoc.mobs.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.mobs.horde.HordeCrowd;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Walkers;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Same camera, light and street without and with walkers. Leave the real infected out of the timing. */
final class HordeAfarScenes {
    private static final List<HordeCrowd> CROWDS = new ArrayList<>();
    private static long[] samples = new long[4096];
    private static long start, last, end;
    private static int limit, fov, expected;
    private static boolean vsync, measuring;
    private static volatile boolean ready;
    private static int frames;

    private HordeAfarScenes() {}

    static void add(List<MobsScenes.Scene> scenes) {
        for (boolean street : new boolean[] {false, true}) for (boolean dusk : new boolean[] {false, true}) {
            for (boolean roof : new boolean[] {true, false}) for (int n : new int[] {0, 60, 300}) {
                String name = "horde_afar_" + (street ? "street" : "open") + (dusk ? "_dusk" : "_day") + (roof ? "_roof_" : "_eye_") + n;
                Vec3 camera = new Vec3(0.5, MobsScenes.GROUND + (roof ? 9 : 0), 0.5);
                scenes.add(new MobsScenes.Scene(name, 0, camera, 0, roof ? 12 : 1, level -> {
                    CROWDS.forEach(HordeCrowd::discard);
                    CROWDS.clear();
                    level.setDayTime(dusk ? 12800 : 6000);
                    ground(level, street, roof);
                    if (n > 0) line(level, n, roof ? 36 : 32, street);
                    expected = n;
                }));
            }
        }
    }

    private static void ground(ServerLevel level, boolean street, boolean roof) {
        int y = (int) MobsScenes.GROUND;
        for (int z = 0; z < 120; z++) for (int x = -9; x <= 9; x++) {
            Block road = !street ? Blocks.GRASS_BLOCK : x == 0 && z % 8 < 4 ? Blocks.WHITE_CONCRETE : Blocks.GRAY_CONCRETE;
            level.setBlockAndUpdate(new BlockPos(x, y - 1, z), road.defaultBlockState());
            for (int h = 0; h < 12; h++) {
                Block wall = roof && h == 8 && Math.abs(x) <= 2 && z <= 1 ? Blocks.STONE : Blocks.AIR;
                if (street && Math.abs(x) >= 6 && h == 0) wall = Blocks.SMOOTH_STONE;
                if (street && Math.abs(x) == 9 && z % 32 > 5 && h < 6 + (z / 32 % 3) * 3) {
                    wall = h % 3 == 1 && z % 4 > 1 ? Blocks.GRAY_STAINED_GLASS : Blocks.BRICKS;
                }
                level.setBlockAndUpdate(new BlockPos(x, y + h, z), wall.defaultBlockState());
            }
        }
    }

    private static void line(ServerLevel level, int count, int distance, boolean street) {
        List<Walkers.Point> road = new ArrayList<>();
        long ground = Walkers.Point.flat(7);
        if (street) ground = Walkers.Point.step(Walkers.Point.step(ground, -6, 1), 6, 1);
        for (int z = 118; z >= 0; z -= 2) road.add(new Walkers.Point(0.5, MobsScenes.GROUND, z + 0.5, ground));
        HordeCrowd crowd = HordeCrowd.place(level, road, count, 712, 118 - distance - 5 * 20 * Walkers.PACE);
        if (crowd == null) throw new IllegalStateException("Could not place the scene crowd");
        CROWDS.add(crowd);
    }

    /** How many are to be there before it is timed. */
    static void expect(int count) {
        expected = count;
    }

    static void begin(Options options) {
        if (!measuring) {
            limit = options.framerateLimit().get();
            vsync = options.enableVsync().get();
            fov = options.fov().get();
            options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
            options.enableVsync().set(false);
            options.fov().set(70);
            measuring = true;
        }
        ready = false;
        start = last = frames = 0;
    }

    static void ready() {
        ready = true;
    }

    static void restore(Options options) {
        if (!measuring) return;
        options.framerateLimit().set(limit);
        options.enableVsync().set(vsync);
        options.fov().set(fov);
        measuring = false;
    }

    /** Start after the client has the right crowd. Neither the server tick rate nor screenshot readback is timed. */
    static boolean frame(String scene) {
        if (!ready) return false;
        long now = System.nanoTime();
        if (start == 0) {
            int present = 0;
            for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
                if (entity instanceof HordeCrowd crowd) present += crowd.count();
                if (entity instanceof HordeSea sea) present += sea.count();
            }
            if (present != expected) return false;
            start = now + 2_000_000_000L;
        }
        if (now < start) return false;
        if (last == 0) {
            last = now;
            end = now + 3_000_000_000L;
            return false;
        }
        if (frames == samples.length) samples = Arrays.copyOf(samples, frames * 2);
        samples[frames++] = now - last;
        last = now;
        if (now < end) return false;
        Arrays.sort(samples, 0, frames);
        double median = (samples[(frames - 1) / 2] + samples[frames / 2]) / 2e6;
        double p95 = samples[(int) Math.ceil(frames * 0.95) - 1] / 1e6;
        LogUtils.getLogger().info("{}: median {} ms, p95 {} ms over {} frames", scene, median, p95, frames);
        return true;
    }
}
