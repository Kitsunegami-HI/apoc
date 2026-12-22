package dev.apoc.anomaly.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * A corridor without an end, {@link #STRETCHES} stretches of it: the same step over its line, once by one it does not know and lets by
 * (as {@code over}), and once by one it takes back ({@code back}). The two should be one picture; so should the two looking back.
 */
final class CorridorScenes {
    /** East from here, its floor at the yard's height: far enough south of the yard to be out of its pictures. */
    private static final int WEST = AnomalyScenes.X - 60, MIDDLE = AnomalyScenes.Z + 40, LONG = 12, STRETCHES = 12;
    /** The line is where the stretch after these begins, and it takes one back by so many. */
    private static final int BEFORE = 7, BACK = 2;
    private static final double LINE = WEST + BEFORE * LONG;
    private static Pig pig;

    private CorridorScenes() {}

    private static void build(ServerLevel level) {
        for (int x = 0; x < STRETCHES * LONG; x++) for (int z = -3; z <= 3; z++) for (int y = -1; y <= 4; y++) {
            level.setBlock(new BlockPos(WEST + x, AnomalyScenes.Y + y, MIDDLE + z), block(x % LONG, y, z), Block.UPDATE_ALL);
        }
        for (int y = 0; y < 4; y++) for (int z = -2; z <= 2; z++) level.setBlockAndUpdate(new BlockPos(WEST + STRETCHES * LONG - 1, AnomalyScenes.Y + y, MIDDLE + z), Blocks.GRAY_CONCRETE.defaultBlockState());
    }

    private static BlockState block(int x, int y, int z) {
        if (y == -1) return (Math.abs(z) == 2 ? Blocks.POLISHED_ANDESITE : (x + z & 1) == 0 ? Blocks.SMOOTH_STONE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState();
        if (y == 4) return Blocks.WHITE_CONCRETE.defaultBlockState();
        if (Math.abs(z) == 3) {
            if (x == 1 && y <= 1) return z < 0 ? Blocks.IRON_BLOCK.defaultBlockState() : Blocks.CYAN_TERRACOTTA.defaultBlockState();
            return (y == 0 ? Blocks.CYAN_TERRACOTTA : y == 1 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.WHITE_CONCRETE).defaultBlockState();
        }
        if (x == 0 && Math.abs(z) == 2) return Blocks.QUARTZ_PILLAR.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        // Two walls half across, one from either side: nobody sees how far it goes on, or where it began.
        if (x == 5 && z <= 0 || x == 8 && z >= 0) return Blocks.WHITE_CONCRETE.defaultBlockState();
        if (x % 4 == 2 && y == 3 && z == 0) return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        return Blocks.AIR.defaultBlockState();
    }

    /** Stands them {@code over} blocks past the line, or before it. */
    private static void stand(ServerLevel level, double over, boolean back) {
        AnomalyScenes.stand(level, LINE + over - AnomalyScenes.X, 0, MIDDLE + 0.5 - AnomalyScenes.Z, back ? 90 : -90, 4);
    }

    private static void away(ServerLevel level) {
        stand(level, -BEFORE * LONG + 4, false);
    }

    private static void pig(ServerLevel level, double over) {
        if (pig != null) pig.discard();
        pig = EntityType.PIG.create(level);
        pig.setNoAi(true);
        pig.moveTo(LINE + over, AnomalyScenes.Y, MIDDLE + 1.5, -90, 0);
        pig.setYHeadRot(-90);
        pig.setYBodyRot(-90);
        level.addFreshEntity(pig);
    }

    /** The player's own client walks on eastwards, and how evenly their eye goes is measured, frame by frame. */
    private static final class Walk {
        private static final Logger LOG = LogUtils.getLogger();
        private static final double[] NONE = {};
        /** Of each frame: when it was, in ticks, and where the eye was. */
        private static final List<double[]> FRAMES = new ArrayList<>();
        private static volatile boolean on;

        static {
            NeoForge.EVENT_BUS.addListener(Walk::frame);
        }

        static void begin() {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                FRAMES.clear();
                on = true;
                mc.options.keyUp.setDown(true);
            });
        }

        private static void frame(RenderFrameEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (!on || mc.level == null || mc.player == null) return;
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            FRAMES.add(new double[] {mc.player.tickCount + event.getPartialTick().getGameTimeDeltaPartialTick(false), eye.x, eye.y, eye.z});
        }

        static void end() {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                on = false;
                mc.options.keyUp.setDown(false);
                double least = Double.MAX_VALUE, most = 0, aside = 0, high = 0;
                int back = 0;
                for (int i = 1; i < FRAMES.size(); i++) {
                    double[] a = FRAMES.get(i - 1), b = FRAMES.get(i);
                    double ticks = b[0] - a[0], step = b[1] - a[1];
                    // Not while they get going, nor by frames with no time between them.
                    if (ticks < 0.02) continue;
                    if (step < -LONG) {
                        back++;
                        step += BACK * LONG;
                        LOG.info("corridor: taken back in frame {}, {} blocks a tick in it, {} in the one before", i, step / ticks, i < 2 ? NONE : (a[1] - FRAMES.get(i - 2)[1]) / (a[0] - FRAMES.get(i - 2)[0]));
                    }
                    if (a[0] - FRAMES.getFirst()[0] < 10) continue;
                    least = Math.min(least, step / ticks);
                    most = Math.max(most, step / ticks);
                    aside = Math.max(aside, Math.abs(b[3] - a[3]));
                    high = Math.max(high, Math.abs(b[2] - a[2]));
                }
                LOG.info("corridor: walked {} frames, taken back {} times; {} to {} blocks a tick, aside by {} and up or down by {} at most in one", FRAMES.size(), back, least, most, aside, high);
            });
        }
    }

    static List<Scene> all() {
        double step = 0.06;
        return List.of(
                new Scene("build", level -> {
                    build(level);
                    double at = LINE - 1.5;
                    AABB area = new AABB(LINE, AnomalyScenes.Y, MIDDLE - 2, LINE + 3, AnomalyScenes.Y + 4, MIDDLE + 3);
                    level.addFreshEntity(AnomalyEntity.of(level, ApocAnomaly.id("endless_corridor"), new Vec3(at, AnomalyScenes.Y + 0.5, MIDDLE + 0.5),
                            new Placement(0, 0, Optional.of(area), List.of(), Optional.of(new Placement.Exit(new Vec3(at - BACK * LONG, AnomalyScenes.Y, MIDDLE + 0.5), 0))), null));
                    away(level);
                }, 80),
                // Straight there from afar: it has not seen them on this side of the line, and lets them be.
                new Scene("over", level -> stand(level, step, false), 60),
                new Scene("over_behind", level -> stand(level, step, true), 40),
                new Scene("away", CorridorScenes::away, 40),
                new Scene("before", level -> stand(level, -0.2, false), 40),
                new Scene("back", level -> stand(level, step, false), 60),
                new Scene("back_behind", level -> stand(level, step - BACK * LONG, true), 40),
                new Scene("away_once_more", CorridorScenes::away, 40),
                // Walking over it as a player does; what the eye does each frame meanwhile is in the log.
                new Scene("walk_from", level -> stand(level, -2.8, false), 30),
                new Scene("walked", level -> Walk.begin(), 32),
                new Scene("away_again", level -> {
                    Walk.end();
                    away(level);
                }, 40),
                // One a few steps behind, seen looking back: where they were, in the first moment after, not on their way.
                new Scene("pig_before", level -> {
                    pig(level, -2.4);
                    stand(level, -0.2, true);
                }, 60),
                new Scene("pig_back_1", level -> stand(level, step, true), 1),
                new Scene("pig_back_2", level -> {}, 1),
                new Scene("pig_back_3", level -> {}, 1),
                new Scene("pig_back", level -> {}, 30));
    }
}
