package dev.apoc.raid.gametest;

import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * What the GameTests wait for, so they hold on a loaded machine: a chunk forced a moment ago may take many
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
}
