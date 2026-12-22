package dev.apoc.anomaly.client.gametest;

import static dev.apoc.anomaly.client.gametest.DugScenes.shot;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/** The black well: from the ground, by day and by night; in at its mouth, up and down; each storey, its two rooms, its floor; and cut in two. */
final class WellScenes {
    private static final int DEPTH = 42;

    private WellScenes() {}

    private static void other(ServerLevel level, int which) {
        DugScenes.place(level, ApocAnomaly.id("black_well_" + which), DEPTH);
    }

    static List<Scene> all() {
        return List.of(
                shot("afar", 100, level -> other(level, 0), 36, 45, 44, 11.5, 47, 11.5),
                shot("near", 40, 21, 47.5, 26, 11.5, 43, 11.5),
                shot("down", 40, 11.5, 52, 15, 11.5, 30, 11.4),
                shot("in", 40, 15.5, 41.5, 16, 7, 30, 9),
                shot("one", 40, 17.5, 30.6, 14, 2, 33, 11),
                shot("one_other", 40, 4, 30.6, 14.5, 18, 31.5, 15),
                shot("two", 40, 17.5, 20.6, 14, 4, 23, 11),
                shot("two_other", 40, 4.6, 20.6, 11.5, 19, 23, 12),
                shot("two_up", 40, 8, 20.6, 17, 10, 26, 19),
                shot("three", 40, 5.4, 12.6, 12, 18, 13, 11),
                shot("three_up", 40, 11.5, 12.6, 15.5, 11.4, 40, 11.4),
                shot("four", 40, 17, 6.4, 15.5, 9, 3, 10),
                shot("study", 40, 4.6, 13.6, 4.6, 1.5, 12.8, 3.5),
                shot("study_out", 40, 4.5, 13.6, 4.5, 3.5, 13.4, 1.5),
                shot("camp", 40, 18.5, 13.6, 18.5, 22, 13, 20.2),
                shot("camp_out", 40, 19.6, 13.6, 17.6, 18.5, 13.2, 21.5),
                shot("night", 60, level -> level.setDayTime(18000), 24, 45, 27, 11.5, 45, 11.5),
                shot("night_down", 40, 11.5, 47, 17, 11.5, 30, 11.4),
                shot("cut", 80, level -> {
                    level.setDayTime(6000);
                    DugScenes.cut(level, Direction.SOUTH, 11);
                }, 11.5, 28, 50, 11.5, 27, 11.5),

                shot("1_near", 100, level -> other(level, 1), 21, 47.5, 26, 11.5, 43, 11.5),
                shot("1_down", 40, 11.5, 50, 14, 11.5, 30, 11.4),
                shot("1_one", 40, 17, 30.6, 14, 4, 32.5, 11),
                shot("1_two", 40, 6.5, 20.6, 15, 18, 23, 10),
                shot("1_two_other", 40, 18, 20.6, 13, 4, 23, 11),
                shot("1_three", 40, 15, 12.6, 19, 5, 13.5, 8),
                shot("1_four", 40, 17, 6.4, 15.5, 9, 3, 10),
                shot("1_cut", 80, level -> DugScenes.cut(level, Direction.SOUTH, 11), 11.5, 28, 50, 11.5, 27, 11.5),

                shot("2_near", 100, level -> other(level, 2), 21, 47.5, 26, 11.5, 43, 11.5),
                shot("2_down", 40, 11.5, 50, 14, 11.5, 30, 11.4),
                shot("2_one", 40, 11.5, 30.6, 18, 11, 32.5, 4),
                shot("2_two", 40, 17, 20.6, 15, 4, 23, 12),
                shot("2_three", 40, 7, 12.6, 9, 17, 14.5, 12),
                shot("2_three_up", 40, 14.5, 12.6, 12.5, 11, 40, 11),
                shot("2_four", 40, 17, 6.4, 15.5, 9, 3, 10),
                shot("2_cut", 80, level -> DugScenes.cut(level, Direction.SOUTH, 11), 11.5, 28, 50, 11.5, 27, 11.5));
    }
}
