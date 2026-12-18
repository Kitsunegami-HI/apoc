package dev.apoc.companion.squad;

import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;

/**
 * A player commanded his companions: posted on the game bus, on the server, after {@link Squads} has written it into his
 * {@link Orders}. The squad brain answers these at once; the orders stay there to read.
 */
public abstract class SquadEvent extends Event {
    private final ServerPlayer leader;

    protected SquadEvent(ServerPlayer leader) {
        this.leader = leader;
    }

    public ServerPlayer leader() {
        return leader;
    }

    /** He gave an order, to all his companions or to one ({@link Order#to}). */
    public static class Ordered extends SquadEvent {
        private final Order order;

        public Ordered(ServerPlayer leader, Order order) {
            super(leader);
            this.order = order;
        }

        public Order order() {
            return order;
        }
    }

    /** He changed the rule of engagement. */
    public static class Engaged extends SquadEvent {
        private final Engagement engagement;

        public Engaged(ServerPlayer leader, Engagement engagement) {
            super(leader);
            this.engagement = engagement;
        }

        public Engagement engagement() {
            return engagement;
        }
    }

    /** He selected one of his companions for the next orders, or let her go (null). */
    public static class Selected extends SquadEvent {
        private final @Nullable Entity companion;

        public Selected(ServerPlayer leader, @Nullable Entity companion) {
            super(leader);
            this.companion = companion;
        }

        public @Nullable Entity companion() {
            return companion;
        }
    }

    /**
     * He gave the word to go in through the door or wall his {@code order} (a way in) is about: a tap on it, or 进 on the
     * wheel. Kept in no slot of his orders: the breach under way takes it.
     */
    public static class Word extends SquadEvent {
        private final Order order;

        public Word(ServerPlayer leader, Order order) {
            super(leader);
            this.order = order;
        }

        /** The way in it is the word for. */
        public Order order() {
            return order;
        }
    }

    /** He pinged: his squad is shown it. With an order in it, {@link Ordered} came first. */
    public static class Pinged extends SquadEvent {
        private final Ping ping;

        public Pinged(ServerPlayer leader, Ping ping) {
            super(leader);
            this.ping = ping;
        }

        public Ping ping() {
            return ping;
        }
    }
}
