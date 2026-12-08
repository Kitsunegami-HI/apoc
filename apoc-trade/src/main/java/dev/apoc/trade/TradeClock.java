package dev.apoc.trade;

import java.time.Instant;
import java.time.ZoneId;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;

/**
 * Real time, as apoc-trade's limits count it: a day is a calendar day in the server's own time zone, so daily limits
 * reset at the server's midnight and keep counting while the server is off. GameTests put a clock of their own in place.
 */
public final class TradeClock {
    private static volatile @Nullable LongSupplier override;

    private TradeClock() {}

    /** Milliseconds since the epoch. */
    public static long millis() {
        LongSupplier o = override;
        return o != null ? o.getAsLong() : System.currentTimeMillis();
    }

    /** Today, as days since 1970-01-01 in the server's time zone. */
    public static long day() {
        return Instant.ofEpochMilli(millis()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();
    }

    /** For GameTests: read time from {@code clock} until called again with null. */
    public static void override(@Nullable LongSupplier clock) {
        override = clock;
    }
}
