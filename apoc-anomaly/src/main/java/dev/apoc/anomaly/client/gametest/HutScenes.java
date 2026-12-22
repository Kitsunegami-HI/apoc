package dev.apoc.anomaly.client.gametest;

import static dev.apoc.anomaly.client.gametest.DugScenes.shot;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * The hut over the corridor: from the ground, by day and by night, and down through all of it; a step before the corridor's line
 * and one over it ({@code before} and {@code back}), which should be one picture, as should the two looking back; and cut in two.
 */
final class HutScenes {
    private static final int DEPTH = 41;
    /** Where the line is, how high the eye there is, and how far up it takes one. */
    private static final double LINE = 9, EYE = 13 + 1.62, BACK = 8;

    private HutScenes() {}

    private static void other(ServerLevel level, int which) {
        DugScenes.place(level, ApocAnomaly.id("corridor_hut_" + which), DEPTH);
    }

    /** In the second, which is the first one's mirror image. */
    private static Scene mirrored(String name, int wait, double x, double y, double z, double toX, double toY, double toZ) {
        return shot("1_" + name, wait, 24 - x, y, z, 24 - toX, toY, toZ);
    }

    static List<Scene> all() {
        return List.of(
                shot("afar", 100, level -> other(level, 0), 34, 45, -18, 12, 44, 14),
                shot("near", 40, 17, 43.6, 1, 11.5, 42.6, 12),
                shot("door", 40, 13.2, 42.6, 9.2, 9.8, 41.8, 17),
                shot("inside", 40, 14.6, 42.6, 12.8, 9, 41.8, 17),
                shot("telephone", 40, 11.4, 42.5, 13.6, 10.5, 41.6, 15.4),
                shot("stairs", 40, 8.6, 42.6, 20.5, 18, 33.5, 20.5),
                shot("first_east", 40, 20.5, 32.6, 20.2, 20.5, 29.5, 5),
                shot("first_north", 40, 20.2, 30.6, 3.5, 5, 27.5, 3.5),
                shot("second_north", 40, 19.6, 22.6, 3.2, 10, 20.5, 4.2),
                shot("odd", 40, 14, 22.6, 2.5, 16.8, 21.9, 5),
                shot("room", 40, 16.3, 22.6, 7.3, 11.6, 21.6, 12),
                shot("window", 40, 15.2, 22.6, 11.4, 13.4, 21.4, 14),
                shot("before", 40, 20.5, EYE, LINE + 0.03, 20.5, EYE - 0.4, 0),
                shot("back", 60, 20.5, EYE, LINE - 0.03, 20.5, EYE - 0.4, 0),
                shot("before_behind", 40, level -> DugScenes.where(level, "back, which was to be at " + (EYE + BACK)), 20.5, EYE, LINE + 0.2, 20.5, EYE - 0.4, 20),
                shot("back_behind", 40, 20.5, EYE + BACK, LINE + 0.2, 20.5, EYE + BACK - 0.4, 20),
                shot("hall", 40, 19.5, 3.6, 5.5, 10, 2.2, 12),
                shot("hall_other", 40, 3.5, 5.5, 4.5, 14, 2, 14),
                shot("middle", 40, 17.2, 4.6, 13.6, 11, 2, 10.5),
                shot("shaft", 40, 14.5, 3.6, 16, 9.5, 30, 9.5),
                shot("out", 40, 8.5, 3.6, 19.8, 4.5, 3.2, 19.5),
                shot("night", 60, level -> level.setDayTime(18000), 24, 44.5, -6, 12, 43, 12),
                shot("cut", 80, level -> {
                    level.setDayTime(6000);
                    DugScenes.cut(level, Direction.SOUTH, 13);
                }, 12, 26, 46, 12, 24, 12),

                shot("1_near", 100, level -> other(level, 1), 7, 43.6, 1, 12.5, 42.6, 12),
                mirrored("inside", 40, 14.6, 42.6, 12.8, 9, 41.8, 17),
                mirrored("stairs", 40, 8.6, 42.6, 20.5, 18, 33.5, 20.5),
                mirrored("first_east", 40, 20.5, 32.6, 20.2, 20.5, 29.5, 5),
                mirrored("second_north", 40, 19.6, 22.6, 3.2, 10, 20.5, 4.2),
                mirrored("odd", 40, 14, 22.6, 2.5, 16.8, 21.9, 5),
                mirrored("room", 40, 16.3, 22.6, 7.3, 11.6, 21.6, 12),
                mirrored("before", 40, 20.5, EYE, LINE + 0.03, 20.5, EYE - 0.4, 0),
                mirrored("back", 60, 20.5, EYE, LINE - 0.03, 20.5, EYE - 0.4, 0),
                mirrored("hall", 40, 20.5, 3.6, 1.8, 20.5, 2.8, 16),
                mirrored("hall_other", 40, 5.5, 5.5, 5.5, 16, 3, 17),
                mirrored("shaft", 40, 14.5, 3.6, 13, 9.5, 30, 8.5),
                mirrored("ledge", 40, 15.5, 11.6, 15.8, 8, 11, 8),
                mirrored("ledge_end", 40, 15.9, 19.6, 13.2, 11.5, 19.4, 15.5),
                mirrored("ledge_window", 40, 15.6, 19.6, 16.4, 13.8, 22.2, 13.5),
                shot("1_cut", 80, level -> DugScenes.cut(level, Direction.SOUTH, 13), 12, 26, 46, 12, 24, 12));
    }
}
