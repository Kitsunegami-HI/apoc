package dev.apoc.raid.gametest;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.director.DirectorIndex;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;

/**
 * What the GameTests wait for and clear away, so they hold on a loaded machine: a chunk forced a moment ago may take many
 * ticks to run its entities when every module's GameTest server runs at once, so tests poll for it each tick
 * ({@code GameTestSequence.thenWaitUntil}) instead of trusting a fixed delay.
 */
final class TestWaits {
    private TestWaits() {}

    /** Whether every chunk within {@code radius} chunks of {@code at} runs entities (spawns go only there). */
    static boolean ticking(ServerLevel level, BlockPos at, int radius) {
        ChunkPos centre = new ChunkPos(at);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (!level.isPositionEntityTicking(new ChunkPos(centre.x + dx, centre.z + dz).getMiddleBlockPosition(at.getY()))) return false;
            }
        }
        return true;
    }

    /** {@link #ticking}, as an assertion to wait on. */
    static void assertTicking(GameTestHelper h, ServerLevel level, BlockPos at, int radius) {
        h.assertTrue(ticking(level, at, radius), "the chunks around " + at.toShortString() + " are not running yet");
    }

    /**
     * Waits each tick until {@code ready} holds, then runs {@code body} once and succeeds. Gives up after {@code maxTicks}
     * (keep it under the test's timeout), running {@code giveUp} first, so what the test set up for the wait (chunks it
     * forced) is not left in the GameTest world, which is kept between runs; then fails saying {@code what}.
     */
    static void waitThen(GameTestHelper h, BooleanSupplier ready, int maxTicks, String what, Runnable giveUp, Runnable body) {
        int[] waited = {0};
        boolean[] gaveUp = {false};
        h.startSequence().thenWaitUntil(() -> {
            if (gaveUp[0] || ready.getAsBoolean()) return;
            if (++waited[0] >= maxTicks) {
                gaveUp[0] = true;
                giveUp.run();
                return;
            }
            throw new GameTestAssertException("still waiting: " + what);
        }).thenExecute(() -> {
            if (gaveUp[0]) throw new GameTestAssertException(what + " after " + maxTicks + " ticks");
            body.run();
        }).thenSucceed();
    }

    /**
     * Takes away the director's monsters in {@code at}'s region that earlier batches left (their arenas are near, and
     * reclaim only runs every 40 ticks, away from every player): they count against this test's caps per region and its
     * budget. A batch runs alone, so nothing of another test's is still in use.
     */
    static void clearDirectorMobs(ServerLevel level, BlockPos at) {
        RegionPos region = RegionPos.of(at);
        List<Mob> left = DirectorIndex.in(level.dimension()).stream().filter(m -> RegionPos.of(m.blockPosition()).equals(region)).toList();
        for (Mob m : left) m.getRootVehicle().getSelfAndPassengers().toList().forEach(Entity::discard);
    }
}
