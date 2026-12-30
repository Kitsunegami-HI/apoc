package dev.apoc.mobs.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.mobs.horde.HordeCrowd;
import dev.apoc.mobs.horde.Walkers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Same camera, light and street without and with walkers. Leave the real infected out of the timing. */
final class HordeAfarScenes {
    private static final List<HordeCrowd> CROWDS = new ArrayList<>();
    private static long start;
    private static int frames;

    private HordeAfarScenes() {}

    static void add(List<MobsScenes.Scene> scenes) {
        for (boolean street : new boolean[] {false, true}) for (boolean dusk : new boolean[] {false, true}) {
            for (int n : new int[] {0, 60, 300}) {
                String name = "horde_afar_" + (street ? "street" : "open") + (dusk ? "_dusk_" : "_day_") + n;
                scenes.add(new MobsScenes.Scene(name, 120, new Vec3(0.5, MobsScenes.GROUND + 3, 0.5), 0, 6, level -> {
                    CROWDS.forEach(HordeCrowd::discard);
                    CROWDS.clear();
                    level.setDayTime(dusk ? 12800 : 6000);
                    if (n == 0) ground(level, street);
                    if (n == 60) line(level, 0, 60);
                    if (n == 300) {
                        line(level, -3, 150);
                        line(level, 3, 150);
                    }
                }));
            }
        }
    }

    private static void ground(ServerLevel level, boolean street) {
        int y = (int) MobsScenes.GROUND;
        for (int z = 0; z < 120; z++) for (int x = -9; x <= 9; x++) {
            Block road = !street ? Blocks.GRASS_BLOCK : x == 0 && z % 8 < 4 ? Blocks.WHITE_CONCRETE : Blocks.GRAY_CONCRETE;
            level.setBlockAndUpdate(new BlockPos(x, y - 1, z), road.defaultBlockState());
            for (int h = 0; h < 12; h++) {
                Block wall = Blocks.AIR;
                if (street && Math.abs(x) == 9 && z % 32 > 5 && h < 6 + (z / 32 % 3) * 3) {
                    wall = h % 3 == 1 && z % 4 > 1 ? Blocks.GRAY_STAINED_GLASS : Blocks.BRICKS;
                }
                level.setBlockAndUpdate(new BlockPos(x, y + h, z), wall.defaultBlockState());
            }
        }
    }

    /** Two abreast for the large scene so all 300 are within 128 blocks. */
    private static void line(ServerLevel level, int x, int count) {
        List<Walkers.Point> road = new ArrayList<>();
        for (int z = count == 60 ? 63 : 116; z >= 0; z -= 2) road.add(new Walkers.Point(x + 0.5, MobsScenes.GROUND, z + 0.5, 3));
        HordeCrowd crowd = HordeCrowd.place(level, road, count, 712 + x, count == 60 ? 36 : 90);
        if (crowd != null) CROWDS.add(crowd);
    }

    static void frame(String scene, int ticks, boolean done) {
        if (ticks < 40) return;
        if (start == 0) start = System.nanoTime();
        else frames++;
        if (done) {
            LogUtils.getLogger().info("{}: {} ms/frame over {} frames", scene, (System.nanoTime() - start) / 1e6 / Math.max(1, frames), frames);
            start = 0;
            frames = 0;
        }
    }
}
