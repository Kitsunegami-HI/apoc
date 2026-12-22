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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;

/**
 * Ball lightning: on its way by day and by night, near, striking a pig and who is by it, scattered, gone and gathering again.
 * A client hears of another time of day only once a second, so what is over in less has a scene before it for that.
 */
final class LightningScenes {
    private static AnomalyEntity one;

    private LightningScenes() {}

    private static Vec3 at(double x, double y, double z) {
        return new Vec3(AnomalyScenes.X + x, AnomalyScenes.Y + y, AnomalyScenes.Z + z);
    }

    private static void put(ServerLevel level, Vec3 at, List<Vec3> route) {
        if (one != null) one.discard();
        one = AnomalyEntity.of(level, ApocAnomaly.id("ball_lightning"), at, new Placement(0, 0, Optional.empty(), route, Optional.empty()), null);
        level.addFreshEntity(one);
    }

    private static void stands(ServerLevel level, EntityType<? extends Mob> type, Vec3 at) {
        Mob mob = type.spawn(level, BlockPos.containing(at), MobSpawnType.COMMAND);
        if (mob != null) mob.setNoAi(true);
    }

    /** A cow and a villager by it, and a pig right in the ball, wherever along its way that is. */
    private static void struck(ServerLevel level) {
        AnomalyScenes.stand(level, 1.5, 0, 7.5, 172, -6);
        stands(level, EntityType.COW, at(3.5, 0, -2.5));
        stands(level, EntityType.VILLAGER, at(-3.5, 0, -1.5));
        stands(level, EntityType.PIG, one.position().add(0, -0.5, 0));
    }

    static List<Scene> all() {
        return List.of(
                new Scene("day", level -> {
                    put(level, at(0.5, 1.5, -2.5), List.of(at(-3.5, 1.5, -5.5), at(4.5, 1.5, -5.5), at(4.5, 1.5, -0.5), at(-3.5, 1.5, -0.5)));
                    AnomalyScenes.stand(level, 0.5, 0, 6.5, 180, 4);
                }, 60),
                new Scene("day_later", level -> {}, 70),
                new Scene("night", level -> level.setDayTime(18000), 60),
                new Scene("night_near", level -> {
                    put(level, at(0.5, 1.6, -1.5), List.of());
                    AnomalyScenes.stand(level, 0.5, 0, 2.5, 180, 2);
                }, 60),
                new Scene("strike_night", LightningScenes::struck, 4),
                new Scene("flung", level -> {}, 9),
                new Scene("gone", level -> {}, 60),
                new Scene("gathering", level -> AnomalyScenes.stand(level, 0.5, 0, 2.5, 180, 2), 145),
                new Scene("nearly", level -> {}, 20),
                new Scene("near", level -> level.setDayTime(6000), 60),
                new Scene("strike", LightningScenes::struck, 4));
    }
}
