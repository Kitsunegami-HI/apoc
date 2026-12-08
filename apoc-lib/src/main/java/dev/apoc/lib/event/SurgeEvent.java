package dev.apoc.lib.event;

import dev.apoc.lib.region.SurgePhase;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

/**
 * The server-wide surge clock (瘴潮; 浊潮 in the standalone mods; the neutral name is pending, see the design doc).
 * apoc-raid runs it and posts these; ark, anomaly and the pack's function hooks follow it. Server side, on the game
 * bus.
 */
public abstract class SurgeEvent extends Event {
    private final MinecraftServer server;

    protected SurgeEvent(MinecraftServer server) {
        this.server = server;
    }

    public MinecraftServer server() {
        return server;
    }

    public static class PhaseChanged extends SurgeEvent {
        private final SurgePhase from;
        private final SurgePhase to;
        private final int season;

        /** @param season which surge of the season this is, from 1 */
        public PhaseChanged(MinecraftServer server, SurgePhase from, SurgePhase to, int season) {
            super(server);
            this.from = from;
            this.to = to;
            this.season = season;
        }

        public SurgePhase from() {
            return from;
        }

        public SurgePhase to() {
            return to;
        }

        public int season() {
            return season;
        }
    }

    /** One wave during {@link SurgePhase#WAVE}. */
    public static class Wave extends SurgeEvent {
        private final int index;

        /** @param index which wave of this surge, from 1 */
        public Wave(MinecraftServer server, int index) {
            super(server);
            this.index = index;
        }

        public int index() {
            return index;
        }
    }
}
