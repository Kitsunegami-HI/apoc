package dev.apoc.lib.service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Where the ferry flies to beside the camp and the safehouses under the ark: {@link #add added} by whoever has such a
 * place (apoc-instance), and listed by apoc-ark at the ferry desk and the panel in the ferry's cockpit. Without any
 * they list what they always have; without apoc-ark nobody asks. On the server thread. Lib 1.56.0.
 */
public interface FerryDestinations {
    /**
     * A line on the ferry's screen.
     *
     * @param id     which it is, told back as it is {@link #chosen}; one no other source has
     * @param detail said beside its name: how many are there, say; may be empty
     */
    record Destination(ResourceLocation id, Component name, Component detail) {}

    /** Where {@code player} may go, as they open the ferry's screen; asked again as they choose. */
    List<Destination> list(ServerPlayer player);

    /**
     * {@code player} chose {@code id}, one of their {@link #list}. What comes of it is the source's to say: a screen of
     * its own first, or {@link Ferry#depart} at once. Nothing at all, and the ferry stays.
     */
    void chosen(ServerPlayer player, ResourceLocation id, Ferry ferry);

    /** The ferry at the berth the player chose at. To be kept as long as they take over it. */
    interface Ferry {
        /**
         * {@code player} sends it off to {@code trip}, as they do to the camp: the countdown, and whoever is on the berth
         * then goes. False, with a line on their action bar, if it does not leave: they are no longer by it, it is away or
         * leaving already, or it may not.
         */
        boolean depart(ServerPlayer player, Trip trip);
    }

    /** One trip there. Asked until everyone is set down or it is called off. */
    interface Trip {
        /** What is told as having brought them ({@link dev.apoc.lib.event.LandingEvent#pod}). */
        ResourceLocation id();

        /** What the countdown calls the place. */
        Component name();

        /** Why {@code player}, who sends it off or stands on the berth as it leaves, may not go; empty if they may. */
        Optional<Component> refusal(ServerPlayer player);

        /** Whether the place is there to be landed at. The ferry waits for it at its berth, up to 30 seconds past the countdown. */
        boolean ready();

        /**
         * Where {@code player} is set down: asked as it leaves, right after their {@link #refusal} and before the next
         * one's, to load the ground there; and again as they are set down. Empty if there is nowhere any more: they stay
         * aboard.
         */
        Optional<Spot> spot(ServerPlayer player);
    }

    /** Where someone is set down: the block their feet are in, and the way they face. */
    record Spot(GlobalPos pos, float yaw) {}

    /** All that were added, in that order. */
    static List<FerryDestinations> all() {
        return List.copyOf(Added.ALL);
    }

    /** Adds a source of them. In a mod's constructor. */
    static void add(FerryDestinations more) {
        Added.ALL.add(more);
    }

    /** What {@link #add} was given. */
    final class Added {
        private static final List<FerryDestinations> ALL = new CopyOnWriteArrayList<>();

        private Added() {}
    }
}
