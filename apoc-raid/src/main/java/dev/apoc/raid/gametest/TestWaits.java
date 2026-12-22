package dev.apoc.raid.gametest;

import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * What the GameTests wait for, so they hold on a loaded machine: a chunk forced a moment ago may take many
 * ticks to run its entities when every module's GameTest server runs at once, so tests poll for it each tick
 * ({@code GameTestSequence.thenWaitUntil}) instead of trusting a fixed delay, and rest a little between
 * ({@link #resting}).
 */
final class TestWaits {
    /** Ticks a test waits at most for what background threads do: resting, at least 10 seconds of real time. */
    static final int TICKS = 2000;
    /** The timeout of a test that waits so, with time for what it does then. */
    static final int TIMEOUT = TICKS + 200;

    private TestWaits() {}

    /**
     * {@code check}, to wait on, resting 5 ms of real time when it does not pass. The GameTest server runs its ticks back
     * to back, so a wait counted in ticks alone may be over in a second or two, while chunks load and light spreads on
     * background threads: with every module's server running at once, those did not get their turn in time.
     */
    static Runnable resting(Runnable check) {
        return () -> {
            try {
                check.run();
            } catch (GameTestAssertException e) {
                LockSupport.parkNanos(5_000_000L);
                throw e;
            }
        };
    }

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
     * Waits each tick until {@code ready} holds, then runs {@code then} once; the test's timeout is {@link #TIMEOUT}. Gives
     * up after {@link #TICKS}, running {@code giveUp} instead, so what the test set up for the wait (chunks it forced) is
     * not left in the GameTest world, which is kept between runs; then fails saying {@code what}.
     */
    static GameTestSequence waitFor(GameTestHelper h, BooleanSupplier ready, String what, Runnable giveUp, Runnable then) {
        int[] waited = {0};
        boolean[] gaveUp = {false};
        return h.startSequence().thenWaitUntil(resting(() -> {
            if (gaveUp[0] || ready.getAsBoolean()) return;
            if (++waited[0] >= TICKS) {
                gaveUp[0] = true;
                giveUp.run();
                return;
            }
            throw new GameTestAssertException("still waiting: " + what);
        })).thenExecute(() -> {
            // In the same step as what follows: a sequence goes on to its next step past one that failed.
            if (gaveUp[0]) throw new GameTestAssertException(what + " after " + TICKS + " ticks");
            then.run();
        });
    }

    /** {@link #waitFor}, the whole test but what it set up before. */
    static void waitThen(GameTestHelper h, BooleanSupplier ready, String what, Runnable giveUp, Runnable body) {
        waitFor(h, ready, what, giveUp, body).thenSucceed();
    }

    /**
     * Several waits one after the other in one test, each with what is done once it is over. When a step fails (or the wait
     * for it is given up after {@link #TICKS}) the rest is not run; either way {@code tidy} is, once, at the end.
     */
    static final class Steps {
        private final Runnable tidy;
        private final GameTestSequence sequence;
        private boolean failed;

        Steps(GameTestHelper h, Runnable tidy) {
            this.tidy = tidy;
            sequence = h.startSequence();
        }

        Steps then(BooleanSupplier ready, String what, Runnable step) {
            int[] waited = {0};
            sequence.thenWaitUntil(resting(() -> {
                if (!failed && !ready.getAsBoolean() && ++waited[0] < TICKS) throw new GameTestAssertException("still waiting: " + what);
            })).thenExecute(() -> {
                if (failed) return;
                try {
                    if (waited[0] >= TICKS) throw new GameTestAssertException(what + " after " + TICKS + " ticks");
                    step.run();
                } catch (RuntimeException e) {
                    failed = true;
                    tidy.run();
                    // Anything else would take the whole server down.
                    throw e instanceof GameTestAssertException ? e : new GameTestAssertException(e.toString());
                }
            });
            return this;
        }

        void succeed() {
            sequence.thenExecute(() -> {
                if (!failed) tidy.run();
            }).thenSucceed();
        }
    }
}
