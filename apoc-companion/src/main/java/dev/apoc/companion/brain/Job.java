package dev.apoc.companion.brain;

import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;

/**
 * One thing the squad brain gives a companion to do (the squad AI plan, 一: 活): what, where about, which way to watch.
 * Her body sees to the rest: the exact spot, how she stands, her gun, her head ({@link dev.apoc.companion.body.JobGoal}).
 *
 * @param kind   what
 * @param key    who it is the same job as, from one round to the next (a place in a player's formation, someone to help)
 * @param leader the player whose order or formation it is; null for none
 * @param anchor where about
 * @param yaw    which way to watch (Minecraft's yaw)
 * @param about  the one it is about (someone to help up, a door's player), or null
 * @param slot   her place in a formation, or null
 * @param high   whether she looks for high ground about the anchor
 * @param halt   for a formation place, how long her player has stood still
 * @param urgent whether she runs to it and drops other things on the way (an order to move, help, a regroup)
 */
public record Job(Kind kind, String key, @Nullable UUID leader, Vec3 anchor, float yaw, @Nullable UUID about, @Nullable SlotKind slot,
                  boolean high, Halt halt, boolean urgent) {
    public enum Kind {
        /** Keep a place in her player's formation (follow, regroup), halting as he halts. */
        FORMATION,
        /** Hold a point: where she stood when told to, or about where she was sent. */
        HOLD,
        /** Fall back to a point and hold it, facing back the way the danger is. */
        RETREAT,
        /** Wait by a door on her player's side, against the wall. */
        STACK,
        /** Watch a doorway from a spot off its line. */
        DOOR,
        /** Go to someone down and help them up. */
        HELP_UP,
        /** Stand by someone being helped up, watching out for the one helping. */
        COVER,
        /** Off duty, or with no one to follow: stay where she is. */
        STAY;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Staying where she is ({@code at}), facing {@code yaw}. */
    public static Job stay(Vec3 at, float yaw) {
        return new Job(Kind.STAY, "stay", null, at, yaw, null, null, false, Halt.MOVING, false);
    }

    /** The same job at another anchor and watch (a formation place as her player goes on). */
    public Job at(Vec3 anchor, float yaw, Halt halt) {
        return new Job(kind, key, leader, anchor, yaw, about, slot, high, halt, urgent);
    }
}
