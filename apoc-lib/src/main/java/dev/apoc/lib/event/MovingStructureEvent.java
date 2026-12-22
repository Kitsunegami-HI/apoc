package dev.apoc.lib.event;

import dev.apoc.lib.service.MovingStructures;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;

/**
 * A structure that changes place has come or is about to go ({@link MovingStructures}). Posted by apoc-ark, on the
 * server thread, on the game bus; not cancellable. Lib 1.40.0.
 */
public abstract class MovingStructureEvent extends Event {
    private final ServerLevel level;
    private final MovingStructures.Standing structure;

    protected MovingStructureEvent(ServerLevel level, MovingStructures.Standing structure) {
        this.level = level;
        this.structure = structure;
    }

    public ServerLevel level() {
        return level;
    }

    public MovingStructures.Standing structure() {
        return structure;
    }

    /** It stands, whole: its blocks, and whoever its markers put in. Its chunks are loaded. */
    public static class Placed extends MovingStructureEvent {
        public Placed(ServerLevel level, MovingStructures.Standing structure) {
            super(level, structure);
        }
    }

    /**
     * It goes: posted before the first of its blocks does, its chunks loaded. Whatever was put into it by other means
     * than its template (blocks grown over it, monsters come to it) is for whoever put it there to clear.
     */
    public static class Leaving extends MovingStructureEvent {
        public Leaving(ServerLevel level, MovingStructures.Standing structure) {
            super(level, structure);
        }
    }
}
