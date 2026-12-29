package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Boats one walks about on while they sail, for whatever comes at them out of the water or over the side. Such a boat is one
 * entity and no blocks: whoever stands on her goes with her and is stopped by her walls without a word, but the game's path
 * finding sees water where her deck is, and nothing can take hold of her. This is for that: to hang on to her, to chain her,
 * to come aboard, and to find one's way there. Provided by apoc-ark, whose boat it is; without it there are none. Lib 1.60.0,
 * the bench 1.61.0.
 *
 * <p>Asked on the server thread. All places are in the world, as the server has the boat in this tick; she moves, so they are
 * asked for again in each. An entity that is no such boat is held, moored and boarded by nobody.
 */
public interface WalkableBoats {
    /** The nearest such boat whose hull is no further than {@code within} from {@code pos}. */
    Optional<Entity> near(ServerLevel level, Vec3 pos, double within);

    /** The one {@code e} stands on or sits in. Not the one it only holds ({@link #hold}). */
    Optional<Entity> under(Entity e);

    /**
     * Where on her side somebody in the water beside her takes hold, nearest to {@code from}: their feet, under water, their
     * hands reaching the gunwale. Asked with somewhere on deck it is the place beside that.
     */
    Vec3 side(Entity boat, Vec3 from);

    /**
     * {@code who} holds her: said in every tick in which it does, and over once it is not. She then goes no faster than
     * {@code slowed} of her usual pace, from 0 to 1; several multiply.
     *
     * <p>Whoever holds her goes along with her and is seen on her, and nothing of her is in their way: they are where whoever
     * says this moves them, to her {@link #side} and from there over it to a place on {@link #deck}. Let go of her, they fall,
     * or stand if they are on deck by then. A player, whom their own client moves, only slows her.
     */
    void hold(Entity boat, Entity who, float slowed);

    /**
     * She is on a chain, {@code length} long from {@code to} to her middle ({@code boat.position()}), depth and all: said in
     * every tick in which she is. She gets no further than that, but may swing round it and come closer; it never draws her in.
     * She slows down over its last few blocks. Caught at its end at full speed she comes to rest within three blocks more, and
     * lies there.
     */
    void moor(Entity boat, Vec3 to, double length);

    /**
     * Where on deck {@code who} comes to stand who gets up from where they are, over the side or by the ladder, out of the
     * water, from a quay or off her roof: the place nearest to them inside the bulwark with room for them. Beside the cabin
     * there is no deck, and it is before or behind that. Empty if there is none.
     */
    Optional<Vec3> deck(Entity boat, Entity who);

    /** The nearest free place on the bench to ride, never the helm. Somebody lying there takes their places too. Lib 1.61.0. */
    Optional<Entity> seat(Entity boat, Entity who);

    /** Whether {@code who} lies on the bench. They go with the boat on their feet, without riding a seat. Lib 1.61.0. */
    default boolean lying(Entity who) {
        return false;
    }

    /**
     * {@code who} is {@link #under aboard} and wants to where {@code to} is aboard, or as near to it as one can stand: the next
     * place to walk to. Empty if there is no way: one of them is not aboard or is on the cabin's roof, or {@code who} is too
     * big for her doors.
     */
    Optional<Way> way(Entity who, Vec3 to);

    /** Pushes open the shut door {@code who} is before, if there is one within their reach. Whether there was. */
    boolean force(Entity boat, Entity who);

    /**
     * @param next the next place to walk to, straight, nothing in between
     * @param shut {@code who} is before a door that is shut, and {@code next} is behind it: it has to be opened first
     */
    record Way(Vec3 next, boolean shut) {}

    WalkableBoats ABSENT = new WalkableBoats() {
        @Override
        public Optional<Entity> near(ServerLevel level, Vec3 pos, double within) {
            return Optional.empty();
        }

        @Override
        public Optional<Entity> under(Entity e) {
            return Optional.empty();
        }

        @Override
        public Vec3 side(Entity boat, Vec3 from) {
            return from;
        }

        @Override
        public void hold(Entity boat, Entity who, float slowed) {}

        @Override
        public void moor(Entity boat, Vec3 to, double length) {}

        @Override
        public Optional<Vec3> deck(Entity boat, Entity who) {
            return Optional.empty();
        }

        @Override
        public Optional<Entity> seat(Entity boat, Entity who) {
            return Optional.empty();
        }

        @Override
        public Optional<Way> way(Entity who, Vec3 to) {
            return Optional.empty();
        }

        @Override
        public boolean force(Entity boat, Entity who) {
            return false;
        }
    };
    ServiceKey<WalkableBoats> KEY = new ServiceKey<>(ApocLib.id("walkable_boats"), WalkableBoats.class, ABSENT);

    static WalkableBoats get() {
        return ApocServices.get(KEY);
    }
}
