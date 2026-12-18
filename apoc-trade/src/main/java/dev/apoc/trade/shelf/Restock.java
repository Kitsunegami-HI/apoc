package dev.apoc.trade.shelf;

import dev.apoc.trade.TradeClock;
import net.minecraft.core.GlobalPos;

/**
 * When a shelf restocks, which is when what each player bought of it stops counting against the offers' limits. A
 * shelf at a trade point or a merchant restocks by the clock, every {@code restock_minutes}; one at a stall that moves
 * (千両屋, which apoc-ark puts down anew in each landing area) restocks when the stall moves, and not with time. Lines with
 * a {@code chance} are drawn for at each restock ({@link Shelf#stocked}).
 */
public sealed interface Restock {
    /** By the clock: every {@code restock_minutes} of the shelf, counted in the server's time zone. */
    Restock CLOCK = new Clock();
    /** {@link #restockAt} of a restock that does not come with time. */
    long NOT_TIMED = -1;

    /** Which stock the shelf sells from now: the purchases made of it since it changed are those that count. */
    long period(Shelf shelf);

    /** When the shelf next restocks, on the server's clock ({@link TradeClock#millis()}); {@link #NOT_TIMED} if not with time. */
    long restockAt(Shelf shelf);

    /**
     * A stall's stock: the same while the stall is kept at {@code where} (千両屋: where its shopkeeper keeps shop, her post);
     * a stall put down anywhere else is stocked afresh.
     */
    static Restock stall(GlobalPos where) {
        return new Stall(where);
    }

    record Clock() implements Restock {
        @Override
        public long period(Shelf shelf) {
            return TradeClock.period(shelf.restockMillis());
        }

        @Override
        public long restockAt(Shelf shelf) {
            return TradeClock.millis() + TradeClock.untilNextPeriod(shelf.restockMillis());
        }
    }

    /**
     * @param where the stall's place: a block and world that move with it
     */
    record Stall(GlobalPos where) implements Restock {
        /**
         * The stall's place as a period: a negative number, so it is never one of the clock's (which count up from 0 at
         * 1970), and another for every other block or world but by a vanishing chance.
         */
        @Override
        public long period(Shelf shelf) {
            long place = where.pos().asLong() * 0x9E3779B97F4A7C15L + where.dimension().location().toString().hashCode();
            return place | Long.MIN_VALUE;
        }

        @Override
        public long restockAt(Shelf shelf) {
            return NOT_TIMED;
        }
    }
}
