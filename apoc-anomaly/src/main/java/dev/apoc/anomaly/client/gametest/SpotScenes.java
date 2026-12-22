package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.List;

/** The anomaly spots as they stand: what is round the anomaly, the pieces that hang over it, and how those have turned a while later. */
final class SpotScenes {
    private static final int DEPTH = 3;

    private SpotScenes() {}

    static List<Scene> all() {
        return List.of(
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
                }, 80));
    }
}
