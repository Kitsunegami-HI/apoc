package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;

/**
 * The two black clouds side by side, the stable one on the left: by day and by night, each near, as each takes a pig, and
 * the torn one gone and gathering again. The stable one leads to another at the far end of the yard.
 */
final class CloudScenes {
    /** Where the stable one, the torn one and the stable one's other end are, from the yard's middle. */
    private static final Vec3 STABLE = new Vec3(-3.5, 1.5, -4.5), TORN = new Vec3(4.5, 1.6, -4.5), OTHER = new Vec3(-7.5, 1.5, 7.5);
    private static AnomalyEntity torn;

    private CloudScenes() {}

    private static AnomalyEntity put(ServerLevel level, String kind, Vec3 at, Vec3 exit, float turn) {
        Optional<Placement.Exit> to = exit == null ? Optional.empty() : Optional.of(new Placement.Exit(in(exit), turn));
        AnomalyEntity one = AnomalyEntity.of(level, ApocAnomaly.id(kind), in(at), new Placement(0, 0, Optional.empty(), List.of(), to), null);
        level.addFreshEntity(one);
        return one;
    }

    private static Vec3 in(Vec3 yard) {
        return yard.add(AnomalyScenes.X, AnomalyScenes.Y, AnomalyScenes.Z);
    }

    private static void pig(ServerLevel level, Vec3 in) {
        EntityType.PIG.spawn(level, BlockPos.containing(in(in).add(0.9, -1, 0.9)), MobSpawnType.COMMAND);
    }

    static List<Scene> all() {
        return List.of(
                new Scene("day", level -> {
                    put(level, "black_cloud", STABLE, OTHER.add(2.5, -1.5, 0), 180);
                    put(level, "black_cloud", OTHER, STABLE.add(0, -1.5, 2.5), 180);
                    torn = put(level, "torn_cloud", TORN, null, 0);
                    AnomalyScenes.stand(level, 0.5, 0, 5.5, 180, 4);
                }, 80),
                new Scene("day_later", level -> {}, 23),
                new Scene("stable_near", level -> AnomalyScenes.stand(level, -2.5, 0, -0.5, 166, 2), 40),
                new Scene("stable_side", level -> AnomalyScenes.stand(level, -7.5, 0, -4.5, -90, 2), 40),
                new Scene("torn_near", level -> AnomalyScenes.stand(level, 3.5, 0, -0.5, -166, 2), 40),
                new Scene("torn_near_later", level -> {}, 11),
                new Scene("night", level -> {
                    level.setDayTime(18000);
                    AnomalyScenes.stand(level, 0.5, 0, 5.5, 180, 4);
                }, 60),
                new Scene("night_stable_near", level -> AnomalyScenes.stand(level, -2.5, 0, -0.5, 166, 2), 40),
                new Scene("night_torn_near", level -> AnomalyScenes.stand(level, 3.5, 0, -0.5, -166, 2), 40),
                new Scene("day_again", level -> {
                    level.setDayTime(6000);
                    AnomalyScenes.stand(level, -1.5, 0, 0.5, 160, 4);
                }, 40),
                new Scene("stable_takes", level -> pig(level, STABLE), 4),
                new Scene("stable_taken", level -> {}, 6),
                new Scene("other_end", level -> AnomalyScenes.stand(level, -1.5, 0, 5.5, 75, 4), 30),
                new Scene("torn_before", level -> AnomalyScenes.stand(level, 2.5, 0, 1.5, -166, 4), 30),
                new Scene("torn_takes", level -> pig(level, TORN), 5),
                new Scene("torn_bursts", level -> {}, 7),
                new Scene("torn_apart", level -> {}, 14),
                new Scene("torn_spent", level -> {}, 60),
                new Scene("torn_gathers", level -> {}, 80),
                new Scene("torn_nearly", level -> {}, 24),
                new Scene("torn_back", level -> {}, 60));
    }
}
