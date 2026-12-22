package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The anomaly spots as they stand: what is round the anomaly, the pieces that hang over it, and how those have turned a while
 * later. The death zone's are in the yard; the others in a meadow, each from as far off as one is to see that something is
 * wrong there, from near by, from where it is at its best, and by night; and all on a slope, for how they end in the ground.
 */
final class SpotScenes {
    private static final int DEPTH = 3;

    private SpotScenes() {}

    /** From {@code x, y, z}, where the feet are, to {@code toX, toY, toZ}, from the yard's middle, on its ground. */
    private record View(double x, double y, double z, double toX, double toY, double toZ) {
        void take(ServerLevel level) {
            double dx = toX - x, dy = toY - y - 1.62, dz = toZ - z;
            AnomalyScenes.stand(level, x, y, z, (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90, (float) (-Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG));
        }
    }

    /** @param slope as steep as apoc-ark will have it ({@code eased_step}), up to the south-east; or level */
    private static void meadow(ServerLevel level, String spot, boolean slope) {
        AnomalyScenes.clear(level);
        Moves.hold("");
        level.getServer().getPlayerList().getPlayers().forEach(p -> p.setGameMode(GameType.CREATIVE));
        for (BlockPos p : BlockPos.betweenClosed(AnomalyScenes.X - 10, AnomalyScenes.Y - 2, AnomalyScenes.Z - 10, AnomalyScenes.X + 10, AnomalyScenes.Y + 5, AnomalyScenes.Z + 10)) {
            int up = p.getY() - AnomalyScenes.Y + 1, top = slope ? Mth.clamp((int) Math.round(0.12 * (p.getX() - AnomalyScenes.X) + 0.09 * (p.getZ() - AnomalyScenes.Z) + 0.3), -1, 2) : 0;
            level.setBlockAndUpdate(p, (up == top ? Blocks.GRASS_BLOCK : up < top ? Blocks.DIRT : Blocks.AIR).defaultBlockState());
        }
        AnomalyScenes.place(level, ApocAnomaly.id("spot/" + spot), DEPTH);
    }

    private static void add(List<Scene> all, String spot, double middle, View near, View best) {
        all.add(new Scene(spot + "_afar", level -> {
            meadow(level, spot, false);
            new View(9, 0, 29, 0, middle, 0).take(level);
        }, 80));
        all.add(new Scene(spot + "_near", near::take, 40));
        all.add(new Scene(spot + "_best", best::take, 40));
        all.add(new Scene(spot + "_night", level -> {
            level.setDayTime(18000);
            new View(5, 0, 15, 0, middle, 0).take(level);
        }, 60));
    }

    private static void onASlope(List<Scene> all, String spot) {
        all.add(new Scene(spot + "_slope", level -> {
            meadow(level, spot, true);
            new View(-9, 5, 10, 0, 0, 0).take(level);
        }, 60));
    }

    /** The player goes up the column that stands at {@code x, z}, two under the ground, and walks out of it to the east ({@link Moves}). */
    private static void ride(List<Scene> all, String spot, double x, double z) {
        all.add(new Scene(spot + "_goes_up", level -> {
            level.setDayTime(6000);
            Moves.begin(level, new Vec3(AnomalyScenes.X + x, AnomalyScenes.Y - 2, AnomalyScenes.Z + z));
            AnomalyScenes.stand(level, x, -2, z, -90, 10);
            Moves.hold("goes up " + spot);
        }, 90));
        all.add(new Scene(spot + "_gets_out", level -> Moves.hold("gets out of " + spot, Minecraft.getInstance().options.keyUp), 12));
        all.add(new Scene(spot + "_out", level -> Moves.hold("has got out of " + spot), 20));
    }

    static List<Scene> all() {
        List<Scene> all = new ArrayList<>(List.of(
                new Scene("afar", level -> {
                    AnomalyScenes.clear(level);
                    AnomalyScenes.place(level, ApocAnomaly.id("spot/crusher_0"), DEPTH);
                    AnomalyScenes.stand(level, 5.5, 1.5, 12.5, 156, 2);
                }, 80),
                new Scene("later", level -> {}, 100),
                new Scene("in", level -> AnomalyScenes.stand(level, 0.5, 0, 5.5, 180, -12), 40),
                new Scene("above", level -> AnomalyScenes.stand(level, 6.5, 12, 9.5, 145, 48), 40),
                new Scene("night", level -> {
                    level.setDayTime(18000);
                    AnomalyScenes.stand(level, 5.5, 1.5, 12.5, 156, 2);
                }, 60),
                new Scene("second", level -> {
                    AnomalyScenes.clear(level);
                    AnomalyScenes.place(level, ApocAnomaly.id("spot/crusher_1"), DEPTH);
                    AnomalyScenes.stand(level, 5.5, 1.5, 12.5, 156, 2);
                }, 80),
                new Scene("third", level -> {
                    AnomalyScenes.clear(level);
                    AnomalyScenes.place(level, ApocAnomaly.id("spot/crusher_2"), DEPTH);
                    AnomalyScenes.stand(level, 5.5, 1.5, 12.5, 156, 2);
                }, 80)));
        add(all, "lightning_0", 3, new View(4, 0, 11, 0, 2, 0), new View(5, 9, 9, 0, 0, 0));
        add(all, "lightning_1", 4, new View(2, 0, 10, 0, 3.5, 0), new View(0.5, 0, 5, 0.5, 2.5, 0));
        add(all, "cloud_0", 5, new View(-2, 0, 11, 0.5, 4, 0), new View(-10, 3.5, -7, 0, 2.5, -1));
        add(all, "cloud_1", 4, new View(4, 0, 11, 0, 3, 0), new View(-8, 5, -8, 0.5, 2, 0));
        add(all, "column_0", 8, new View(1, 0, 13, 0, 7, 0), new View(-9, 19, 6, 2, 14, 0));
        ride(all, "column_0", -2.5, 0.5);
        add(all, "column_1", 9, new View(4, 0, 12, 0, 8, 0), new View(8, 21, 9, 0, 16, 0));
        ride(all, "column_1", 0.5, 0.5);
        add(all, "bubble_0", 3, new View(-6, 0, 9, 0, 3, 0), new View(0.5, 0, 6.5, 0.5, 3.5, -2));
        add(all, "bubble_1", 4, new View(4, 0, 12, 0, 4, 0), new View(-7, 0, 6, 0, 3.5, 0));
        add(all, "echo_0", 2, new View(3, 0, 10, 0, 1, 0), new View(4, 8, 10, 0, 0, 0));
        add(all, "echo_1", 2, new View(1, 0, 10, 0, 1.5, 0), new View(1, 3.5, 5, 0, 0, 0));
        for (String spot : List.of("crusher_0", "crusher_1", "crusher_2", "lightning_0", "lightning_1", "cloud_0", "cloud_1", "column_0", "column_1", "bubble_0", "bubble_1", "echo_0", "echo_1")) onASlope(all, spot);
        return List.copyOf(all);
    }
}
