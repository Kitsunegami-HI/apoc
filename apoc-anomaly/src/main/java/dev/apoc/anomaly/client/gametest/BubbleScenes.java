package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The slow bubble: by day, near, by night, in the rain, with an arrow on its way through it, and from within, dry and in the rain; then the player walks in, jumps and walks out ({@link Moves}). */
final class BubbleScenes {
    private static final Vec3 MIDDLE = new Vec3(AnomalyScenes.X + 0.5, AnomalyScenes.Y + 2.2, AnomalyScenes.Z - 2.5);

    private BubbleScenes() {}

    static List<Scene> all() {
        return List.of(
                new Scene("day", level -> {
                    level.addFreshEntity(AnomalyEntity.of(level, ApocAnomaly.id("slow_bubble"), MIDDLE, Placement.NONE, null));
                    AnomalyScenes.stand(level, 4.5, 0, 9.5, 160, 2);
                }, 80),
                new Scene("near", level -> AnomalyScenes.stand(level, 1.5, 0, 4, 172, -6), 40),
                new Scene("night", level -> {
                    level.setDayTime(18000);
                    AnomalyScenes.stand(level, 2.5, 0, 6.5, 166, 0);
                }, 40),
                new Scene("day_again", level -> {
                    level.setDayTime(6000);
                    AnomalyScenes.stand(level, 1.5, 0, 3.5, 172, -2);
                }, 40),
                new Scene("arrow", BubbleScenes::shoot, 14),
                new Scene("rain", level -> {
                    rain(level, true);
                    AnomalyScenes.stand(level, 4.5, 0, 8.5, 160, 0);
                    EntityType.PIG.spawn(level, BlockPos.containing(MIDDLE.add(-1.5, -2, 1)), MobSpawnType.COMMAND);
                }, 140),
                new Scene("rain_near", level -> AnomalyScenes.stand(level, 1.5, 0, 3, 172, -8), 40),
                new Scene("rain_from_within", level -> AnomalyScenes.stand(level, 0.5, 0, -2.5, 20, -8), 40),
                new Scene("from_within", level -> rain(level, false), 160),
                new Scene("walks_in", level -> {
                    level.getEntitiesOfClass(Pig.class, new AABB(BlockPos.containing(MIDDLE)).inflate(16)).forEach(Pig::discard);
                    Moves.begin(level, MIDDLE);
                    AnomalyScenes.stand(level, -5.5, 0, -2.5, -90, 0);
                    Moves.hold("walks in", Minecraft.getInstance().options.keyUp);
                }, 60),
                new Scene("jumps", level -> Moves.hold("jumps", Minecraft.getInstance().options.keyJump), 20),
                new Scene("comes_down", level -> Moves.hold("comes down"), 50),
                new Scene("walks_out", level -> Moves.hold("walks out", Minecraft.getInstance().options.keyUp), 110));
    }

    private static void rain(ServerLevel level, boolean on) {
        level.setWeatherParameters(on ? 0 : 6000, on ? 6000 : 0, on, false);
    }

    private static void shoot(ServerLevel level) {
        Arrow arrow = new Arrow(level, MIDDLE.x - 7, MIDDLE.y - 0.6, MIDDLE.z + 1.2, new ItemStack(Items.ARROW), null);
        arrow.setDeltaMovement(3, 0.05, 0);
        level.addFreshEntity(arrow);
    }
}
