package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;

/** The death zone: from afar, near, by night, going off with a pig in it, spent, and as it recovers. */
final class CrusherScenes {
    private static AnomalyEntity one;

    private CrusherScenes() {}

    static List<Scene> all() {
        return List.of(
                new Scene("afar", level -> {
                    one = AnomalyEntity.of(level, ApocAnomaly.id("crusher"), new Vec3(AnomalyScenes.X + 0.5, AnomalyScenes.Y + 1.5, AnomalyScenes.Z - 2.5), Placement.NONE, null);
                    level.addFreshEntity(one);
                }, 60),
                new Scene("near", level -> AnomalyScenes.stand(level, 1.5, 0, 2.5, 168, 6), 40),
                new Scene("night", level -> {
                    level.setDayTime(18000);
                    AnomalyScenes.stand(level, 1.5, 0, 4.5, 168, 4);
                }, 40),
                new Scene("day_again", level -> level.setDayTime(6000), 40),
                new Scene("going_off", level -> {
                    AnomalyScenes.stand(level, 3.5, 0, 3.5, 150, 6);
                    EntityType.PIG.spawn(level, BlockPos.containing(one.position().add(1, -1, 0)), MobSpawnType.COMMAND);
                }, 9),
                new Scene("let_go", level -> {}, 1),
                new Scene("spent", level -> {}, 40),
                new Scene("recovering", level -> {}, 55),
                new Scene("back", level -> {}, 60));
    }
}
