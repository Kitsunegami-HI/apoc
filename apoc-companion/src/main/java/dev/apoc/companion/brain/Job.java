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
 * @param urgent whether she runs to it and drops other things on the way (an order to move, help, a regroup); in a
 *               bounding retreat, whether she is one of those moving back (else she keeps them down)
 * @param leash  in a fight, how far from the anchor she may take her position (blocks); 0 otherwise
 */
public record Job(Kind kind, String key, @Nullable UUID leader, Vec3 anchor, float yaw, @Nullable UUID about, @Nullable SlotKind slot,
                  boolean high, Halt halt, boolean urgent, double leash) {
    /** A job with no leash: any but a fight's. */
    public Job(Kind kind, String key, @Nullable UUID leader, Vec3 anchor, float yaw, @Nullable UUID about, @Nullable SlotKind slot, boolean high,
               Halt halt, boolean urgent) {
        this(kind, key, leader, anchor, yaw, about, slot, high, halt, urgent, 0);
    }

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
        /**
         * Work at the door (or wall) of a way in (design doc: 实际做法：突入): open it, throw a flashbang in, stick a charge on
         * it, set the charge off. What, the brain says ({@link SquadBrain#work}).
         */
        BREACH,
        /** Go in through a door to her spot in the room (a corner, straight ahead, by the door) and hold it. */
        ENTER,
        /**
         * Follow her player through the doorway at the anchor (into the next room, his way the yaw), slicing the pie on
         * her way: the first of them through.
         */
        PIE,
        /** Go to someone down and help them up. */
        HELP_UP,
        /**
         * Go to one of the squad held ({@code about}: 待救, waiting to be rescued) and bring her round with a surgery kit she
         * carries, kneeling at her for the kit's time (design doc: companions, 倒下、待救和复活). Ordered, she runs there
         * ({@code urgent}); on her own, she is in no hurry.
         */
        RESCUE,
        /**
         * Stand by someone being seen to (helped up, treated, treating herself), watching out for them: between them and
         * the enemy, or, by one treating herself, the way she watched.
         */
        COVER,
        /**
         * Treat someone of the squad ({@code about}) with what she carries: herself where she is, or another, whom she goes
         * to first (design doc: companions, squad AI, 实际做法：救治).
         */
        TREAT,
        /**
         * Mend a worn piece of her own armour where she is, with what she carries, at a quiet moment (design doc: companions,
         * squad AI, 修护甲; {@link ArmourRepair}).
         */
        REPAIR,
        /**
         * Out of a fight, clear her jammed gun where she stands (design doc: companions, squad AI, 卡壳; {@link Jams}). In a
         * fight her fighting body clears it in cover, at her fight.
         */
        CLEAR,
        /**
         * After a fight, top off her gun where she stands, once (design doc: companions, squad AI, 打完补弹; {@link TopOff}):
         * on her sidearm, her primary back first.
         */
        RELOAD,
        /**
         * In a fight: take a position of her own within {@code leash} of the anchor (her player, or the point held), in
         * cover, and fight her target ({@code about}) from it as the rule of engagement lets her.
         */
        FIGHT,
        /**
         * A bound of a retreat under fire: move back to cover about the anchor ({@code urgent}), or keep them down from
         * where she is while the others do.
         */
        BOUND,
        /** In a retreat under fire: drag one of the squad who is down ({@code about}) back to about the anchor. */
        DRAG,
        /**
         * Go to the bed her player ordered her into (its head at the anchor, the yaw from its foot to its head) and lie down
         * in it, awake (design doc: companions, squad AI, 躺上去): once she lies there the order is done.
         */
        BED,
        /** Off duty, or with no one to follow: stay where she is. */
        STAY,
        /** Approach a marked pod to collect the assigned portion, then resume the standing job. */
        RESUPPLY,
        /** At ease with the owner, or gathering at a meal. Never a standing tactical order. */
        SOCIAL,
        SEARCH;

        /** Whether it is fought out by her fighting body ({@code body.Fight}): a position in a fight, a bound back, a drag. */
        public boolean fighting() {
            return this == FIGHT || this == BOUND || this == DRAG;
        }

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
        return new Job(kind, key, leader, anchor, yaw, about, slot, high, halt, urgent, leash);
    }
}
