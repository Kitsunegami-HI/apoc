package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * An old tram that comes out of nowhere, stops at a platform for whoever is there to walk in, and takes them elsewhere:
 * into another dimension, as if they had only ridden on. Provided by apoc-ark, whose the tram is; what sends for one and
 * says where it goes is another's ({@link Trip}; apoc-instance). Without apoc-ark none comes. On the server thread. Lib 1.62.0.
 *
 * <p>It forms at the near end of its track, drives in, stands with its doors open until the trip says it {@link Trip#goes},
 * rings twice, shuts them and leaves. With nobody in it, it is gone at the far end. Those who are in it ride into the dark,
 * and are in the same place in another tram, on the track they were {@link Trip#onward brought} to, as the lights come on.
 */
public interface Trams {
    /** Which side of it, as it goes, the platform is on. */
    enum Side {
        LEFT, RIGHT
    }

    /**
     * A straight piece of track beside a platform.
     *
     * @param stop   the block over the ground, in the middle of the track, where the tram's middle comes to stand; its floor
     *               is a block over that one's bottom, as the platform's is to be
     * @param way    the way it goes
     * @param doors  where the platform is
     * @param before how many blocks of track lie before the stop
     * @param after  and how many after it
     */
    record Track(BlockPos stop, Direction way, Side doors, int before, int after) {}

    /** What a tram does, as whoever sent for it has it. Asked while it lasts; not saved, and neither is the tram. */
    interface Trip {
        /** What the board on its front says. */
        Component board();

        /** Whether it shuts its doors now: asked in every tick it stands with them open. */
        boolean goes(Tram tram);

        /**
         * Where those in it get to: asked in every tick from shortly after it left with somebody in it, until it is said. They
         * are in the dark meanwhile. Nothing within ten seconds, and they are back on the platform.
         */
        Optional<Onward> onward(Tram tram);

        /** {@code player} is in it, and in its level, from now on: they came with it. */
        default void brought(ServerPlayer player, Tram tram) {}

        /**
         * Whether {@code one}, a companion or a player somewhere in its level, is in the place that all companions leave with
         * it, whatever they were told and whatever ails them; only those whose player is there too, and not in it, stay with
         * them. Nobody is, unless it is said: then those go who go with a player through any change of dimension.
         */
        default boolean leaves(Entity one) {
            return false;
        }

        /** It is gone. */
        default void over(Tram tram) {}
    }

    /** Where it goes on: the track it comes in on there, and what it does then. */
    record Onward(ServerLevel level, Track track, Trip trip) {}

    /** One that is on its way, or stands. */
    interface Tram {
        Entity entity();

        Track track();

        /** The players in it. */
        List<ServerPlayer> riders();

        /** For how many ticks it has stood with its doors open; 0 before that. */
        int stood();

        /** Whether it stands, and can be walked into. */
        boolean open();

        /** Whether it has left the stop. */
        boolean left();
    }

    /** Sends one in on {@code track}; empty if none can come. */
    Optional<Tram> send(ServerLevel level, Track track, Trip trip);

    Trams ABSENT = (level, track, trip) -> Optional.empty();
    ServiceKey<Trams> KEY = new ServiceKey<>(ApocLib.id("trams"), Trams.class, ABSENT);

    static Trams get() {
        return ApocServices.get(KEY);
    }
}
