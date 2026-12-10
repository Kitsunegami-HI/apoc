package dev.apoc.lib.event;

import dev.apoc.lib.service.PickupQuery;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * A pickup is called to a landing pad ({@link PickupQuery}), and then either leaves or is called off: each
 * {@link Called} is followed by one {@link Leaving} and then one {@link Departed}, or by one {@link Cancelled}, unless
 * the server stops first. apoc-raid posts these and does the extracting; apoc-ark's craft only follows them. Server
 * side, on the game bus; not cancellable. Lib 1.5.0; {@link Leaving} 1.8.0.
 */
public abstract class PickupEvent extends Event {
    private final ServerLevel level;
    private final PickupQuery.Pad pad;

    protected PickupEvent(ServerLevel level, PickupQuery.Pad pad) {
        this.level = level;
        this.pad = pad;
    }

    public ServerLevel level() {
        return level;
    }

    public PickupQuery.Pad pad() {
        return pad;
    }

    /** Someone called it: it is on its way, will stand on the pad for a while, and leave. */
    public static class Called extends PickupEvent {
        private final ServerPlayer by;
        private final int arrivesIn;
        private final int leavesIn;

        /**
         * @param arrivesIn ticks from now until it is down on the pad
         * @param leavesIn  ticks from now until it leaves with those aboard
         */
        public Called(ServerLevel level, PickupQuery.Pad pad, ServerPlayer by, int arrivesIn, int leavesIn) {
            super(level, pad);
            this.by = by;
            this.arrivesIn = arrivesIn;
            this.leavesIn = leavesIn;
        }

        public ServerPlayer by() {
            return by;
        }

        public int arrivesIn() {
            return arrivesIn;
        }

        public int leavesIn() {
            return leavesIn;
        }
    }

    /**
     * It leaves, with those aboard; nothing calls it off any more. A craft that takes its time to be off says how long
     * ({@link #take}): {@link Departed} follows that much later, at once by default, and those still aboard by then
     * ({@link dev.apoc.lib.service.PickupCraft}) are extracted. Whom it does not have aboard any more right after this
     * (the downed, who cannot sit) are extracted at once.
     */
    public static class Leaving extends PickupEvent {
        private final List<ServerPlayer> aboard;
        private int takes;

        public Leaving(ServerLevel level, PickupQuery.Pad pad, List<ServerPlayer> aboard) {
            super(level, pad);
            this.aboard = List.copyOf(aboard);
        }

        public List<ServerPlayer> aboard() {
            return aboard;
        }

        /** Ticks from now until it has {@link Departed}. */
        public int takes() {
            return takes;
        }

        /** It takes {@code ticks} to be off; the longest that anyone says counts. */
        public void take(int ticks) {
            takes = Math.max(takes, ticks);
        }
    }

    /** It left. */
    public static class Departed extends PickupEvent {
        private final List<ServerPlayer> taken;

        public Departed(ServerLevel level, PickupQuery.Pad pad, List<ServerPlayer> taken) {
            super(level, pad);
            this.taken = List.copyOf(taken);
        }

        /** Who went with it: by now extracted, and no longer there. Empty if it left without anyone. */
        public List<ServerPlayer> taken() {
            return taken;
        }
    }

    /** It was called off before it left: the pad stopped working (its safehouse fell, its beacon is gone). */
    public static class Cancelled extends PickupEvent {
        public Cancelled(ServerLevel level, PickupQuery.Pad pad) {
            super(level, pad);
        }
    }
}
