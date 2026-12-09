package dev.apoc.lib.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringRepresentable;
import net.neoforged.bus.api.Event;

/**
 * The map-wide disasters other than the surge (decision 38: ash storms, cold snaps, acid rain…). apoc-raid runs their
 * schedule and posts these; apoc-trade prices by them, other mods may follow them, and the pack hangs functions on
 * {@code #apoc:hooks/disaster/<phase>} (see {@link dev.apoc.lib.hook.FunctionHooks}). The surge keeps its own
 * {@link SurgeEvent}. Server side, on the game bus; not cancellable. Without apoc-raid there are none.
 * Contract request #111, lib 1.2.0.
 */
public abstract class DisasterEvent extends Event {
    private final MinecraftServer server;
    private final ResourceLocation disaster;

    protected DisasterEvent(MinecraftServer server, ResourceLocation disaster) {
        this.server = server;
        this.disaster = disaster;
    }

    public MinecraftServer server() {
        return server;
    }

    /** Which disaster, such as {@code apoc_raid:ash_storm}. */
    public ResourceLocation disaster() {
        return disaster;
    }

    /** A disaster moves on a phase: it starts with {@code CALM → WARNING} and ends with {@code EASING → CALM}. */
    public static class PhaseChanged extends DisasterEvent {
        private final Phase from;
        private final Phase to;
        private final int index;

        /** @param index which disaster this is since the world began, from 1 */
        public PhaseChanged(MinecraftServer server, ResourceLocation disaster, Phase from, Phase to, int index) {
            super(server, disaster);
            this.from = from;
            this.to = to;
            this.index = index;
        }

        public Phase from() {
            return from;
        }

        public Phase to() {
            return to;
        }

        public int index() {
            return index;
        }
    }

    public enum Phase implements StringRepresentable {
        /** None on. */
        CALM("calm"),
        /** Coming: signs in the sky and on the HUD. */
        WARNING("warning"),
        /** In full force. */
        ACTIVE("active"),
        /** Wearing off. */
        EASING("easing");

        public static final StringRepresentable.EnumCodec<Phase> CODEC = StringRepresentable.fromEnum(Phase::values);

        private final String name;

        Phase(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
