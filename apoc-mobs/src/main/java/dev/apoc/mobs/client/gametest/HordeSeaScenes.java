package dev.apoc.mobs.client.gametest;

import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.threat.Peril;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A sea of thousands about a small town, from a roof in the middle of it and from the street: what it looks like, and what it costs. */
final class HordeSeaScenes {
    private static final List<HordeSea> SEAS = new ArrayList<>();
    private static boolean built;

    private HordeSeaScenes() {}

    static void add(List<MobsScenes.Scene> scenes) {
        int y = (int) MobsScenes.GROUND;
        for (String when : new String[] {"day", "dusk", "night"}) for (int n : new int[] {0, 2400, 6000}) {
            scene(scenes, "horde_sea_" + when + "_roof_" + n, new Vec3(0.5, y + 16, 0.5), 20, 14, when, n, 1300);
        }
        // Half of them on their way.
        scene(scenes, "horde_sea_ebbing_day", new Vec3(0.5, y + 16, 0.5), 20, 14, "day", 6000, 1300);
        scene(scenes, "horde_sea_coming_day", new Vec3(0.5, y + 16, 0.5), 20, 10, "day", 6000, 420);
        scene(scenes, "horde_sea_coming_night", new Vec3(0.5, y + 16, 0.5), 20, 10, "night", 6000, 420);
        scene(scenes, "horde_sea_street_dusk", new Vec3(-7.5, y, 2.5), 0, 0, "dusk", 6000, 1300);
        scene(scenes, "horde_sea_house_day", new Vec3(0.5, y + 16, 0.5), 45, 30, "day", 6000, 1300);
    }

    private static void scene(List<MobsScenes.Scene> scenes, String name, Vec3 camera, float yaw, float pitch, String when, int count, int since) {
        scenes.add(new MobsScenes.Scene(name, 0, camera, yaw, pitch, level -> {
            SEAS.forEach(HordeSea::discard);
            SEAS.clear();
            level.setDayTime(switch (when) {
                case "day" -> 3000;
                case "dusk" -> 12700;
                default -> 18000;
            });
            town(level);
            HordeAfarScenes.expect(count);
            if (count == 0) return;
            Peril.everywhere(5);
            HordeSea sea = HordeSea.place(level, new Vec3(0.5, MobsScenes.GROUND, 0.5), count, 712, 0, since);
            if (sea == null) throw new IllegalStateException("Could not place the sea");
            SEAS.add(sea);
            if (name.contains("ebbing")) for (int i = 0; i < count; i += 2) sea.send(i);
        }));
    }

    /** Houses of one to three floors along streets sixteen apart, and a tower in the middle to stand on. */
    private static void town(ServerLevel level) {
        if (built) return;
        built = true;
        int y = (int) MobsScenes.GROUND;
        for (int bx = -9; bx <= 9; bx++) for (int bz = -9; bz <= 9; bz++) {
            int h = Math.floorMod(bx * 31 + bz * 17, 7), x0 = bx * 16 - 4, z0 = bz * 16 - 4, high = bx == 0 && bz == 0 ? 16 : h == 0 ? 0 : 3 + h / 3 * 4;
            for (int x = x0 - 4; x < x0 + 12; x++) for (int z = z0 - 4; z < z0 + 12; z++) {
                boolean house = x >= x0 && x < x0 + 8 && z >= z0 && z < z0 + 8;
                set(level, x, y - 1, z, house ? Blocks.STONE : x < x0 - 1 || z < z0 - 1 ? Blocks.GRAY_CONCRETE : Blocks.GRASS_BLOCK);
                if (!house) continue;
                boolean wall = x == x0 || x == x0 + 7 || z == z0 || z == z0 + 7;
                for (int k = 0; k < high; k++) {
                    if (wall) set(level, x, y + k, z, k % 4 == 1 && (x + z) % 3 != 0 ? Blocks.GRAY_STAINED_GLASS : h % 2 == 0 ? Blocks.BRICKS : Blocks.LIGHT_GRAY_CONCRETE);
                    else if (k == high - 1) set(level, x, y + k, z, Blocks.STONE);
                }
            }
        }
    }

    private static void set(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }
}
