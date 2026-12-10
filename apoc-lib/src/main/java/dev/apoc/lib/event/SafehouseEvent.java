package dev.apoc.lib.event;

import dev.apoc.lib.service.SafehouseQuery;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;

/**
 * A safehouse starts or falls ({@link SafehouseQuery}). apoc-facility posts these, once the query already answers
 * accordingly. Server side, on the game bus; not cancellable. Lib 1.4.0, #185.
 */
public abstract class SafehouseEvent extends Event {
    private final ServerLevel level;
    private final SafehouseQuery.Safehouse safehouse;

    protected SafehouseEvent(ServerLevel level, SafehouseQuery.Safehouse safehouse) {
        this.level = level;
        this.safehouse = safehouse;
    }

    public ServerLevel level() {
        return level;
    }

    public SafehouseQuery.Safehouse safehouse() {
        return safehouse;
    }

    /** Its generator was started. */
    public static class Started extends SafehouseEvent {
        private final @Nullable ServerPlayer by;

        public Started(ServerLevel level, SafehouseQuery.Safehouse safehouse, @Nullable ServerPlayer by) {
            super(level, safehouse);
            this.by = by;
        }

        /** Who started it, if a player did. */
        public @Nullable ServerPlayer by() {
            return by;
        }
    }

    /** Its generator was broken while it was on. */
    public static class Fallen extends SafehouseEvent {
        private final @Nullable Entity by;

        public Fallen(ServerLevel level, SafehouseQuery.Safehouse safehouse, @Nullable Entity by) {
            super(level, safehouse);
            this.by = by;
        }

        /** What broke it, if anything did. */
        public @Nullable Entity by() {
            return by;
        }
    }
}
