package dev.apoc.ark.gametest;

import java.util.concurrent.locks.LockSupport;

/** For the tests that wait on other threads. */
final class Waits {
    private Waits() {}

    /**
     * {@code check}, to wait on, after a wait of 5 ms: so each tick spent waiting takes at least that long. The GameTest
     * server does not wait between ticks, and chunks come in on other threads (from the world's files, in a world kept from
     * run to run): a time limit in ticks alone may be over before a chunk has. As {@code PregenTests} and
     * {@code VoyageTests} do.
     */
    static Runnable eachTick(Runnable check) {
        return () -> {
            rest();
            check.run();
        };
    }

    /**
     * 5 ms of real time. Parked once, the server thread may be woken at once: other threads that hand it work (chunks
     * loaded, light) unpark it.
     */
    static void rest() {
        long until = System.nanoTime() + 5_000_000L;
        for (long left = 5_000_000L; left > 0; left = until - System.nanoTime()) LockSupport.parkNanos(left);
    }
}
