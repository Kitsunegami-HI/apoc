package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The inverted column, with a floor to get out on beside its top: by day, near, by night, with things falling up in it and
 * hanging at its top; and then the player themselves goes up in it, sinks, goes up again, walks out onto the floor, and off
 * its edge ({@link Moves}).
 */
final class ColumnScenes {
    private static final int HIGH = 14;
    private static final Vec3 FOOT = new Vec3(AnomalyScenes.X + 0.5, AnomalyScenes.Y, AnomalyScenes.Z - 2.5);

    private ColumnScenes() {}

    static List<Scene> all() {
        return List.of(
                new Scene("day", level -> {
                    // A shaft's upper floor, its top a block under the column's.
                    for (BlockPos p : BlockPos.betweenClosed(AnomalyScenes.X - 5, AnomalyScenes.Y + HIGH - 2, AnomalyScenes.Z - 5, AnomalyScenes.X - 2, AnomalyScenes.Y + HIGH - 2, AnomalyScenes.Z)) {
                        level.setBlockAndUpdate(p, ((p.getX() + p.getZ()) % 2 == 0 ? Blocks.STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS).defaultBlockState());
                    }
                    level.addFreshEntity(AnomalyEntity.of(level, ApocAnomaly.id("inverted_column"), FOOT, new Placement(1.5f, HIGH, Optional.empty(), List.of(), Optional.empty()), null));
                    AnomalyScenes.stand(level, 6.5, 0, 9.5, 150, -22);
                }, 80),
                new Scene("near", level -> AnomalyScenes.stand(level, 2.5, 0, 2.5, 158, -12), 40),
                new Scene("night", level -> {
                    level.setDayTime(18000);
                    AnomalyScenes.stand(level, 2.5, 0, 4.5, 162, -14);
                }, 40),
                new Scene("day_again", level -> {
                    level.setDayTime(6000);
                    AnomalyScenes.stand(level, 3.5, 0, 3.5, 150, -22);
                }, 40),
                new Scene("falling_up", ColumnScenes::drop, 18),
                new Scene("hanging", level -> AnomalyScenes.stand(level, 5.5, HIGH - 0.8, 1.5, 128, 0), 70),
                new Scene("goes_up", level -> {
                    Moves.begin(level, FOOT);
                    AnomalyScenes.stand(level, 0.5, 0, -2.5, 90, 10);
                    Moves.hold("goes up");
                }, 90),
                new Scene("sinks", level -> Moves.hold("sinks", Minecraft.getInstance().options.keyShift), 40),
                new Scene("goes_up_again", level -> Moves.hold("goes up again"), 60),
                new Scene("walks_out", level -> Moves.hold("walks out", Minecraft.getInstance().options.keyUp), 16),
                new Scene("falls", level -> {
                    Moves.hold("walks on and falls", Minecraft.getInstance().options.keyUp);
                    Moves.look(90, 62);
                }, 31),
                new Scene("fell", level -> {
                    Moves.hold("has fallen");
                    Moves.look(-90, -28);
                }, 40));
    }

    private static void drop(ServerLevel level) {
        EntityType.PIG.spawn(level, BlockPos.containing(FOOT.add(0.5, 0, 0)), MobSpawnType.COMMAND);
        EntityType.HUSK.spawn(level, BlockPos.containing(FOOT.add(-0.8, 0, 0.4)), MobSpawnType.COMMAND);
        for (int i = 0; i < 4; i++) {
            ItemStack of = new ItemStack(List.of(Items.IRON_INGOT, Items.BREAD, Items.BUCKET, Items.OAK_PLANKS).get(i));
            level.addFreshEntity(new ItemEntity(level, FOOT.x + 0.4 * i - 0.6, FOOT.y + 0.3 + 0.5 * i, FOOT.z + 0.7, of, 0, 0, 0));
        }
    }
}
