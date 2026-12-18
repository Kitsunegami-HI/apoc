package dev.apoc.companion.brain;

/**
 * What following companions do while their player stands still (the squad AI plan, 五: 玩家停下来): after
 * {@link #WATCH_AFTER} ticks each steps to a spot that sees her side and faces out; after {@link #RING_AFTER} they crouch
 * in a ring facing out; after {@link #REST_AFTER}, with no enemy known, they rest by turns, one keeping watch. When he
 * moves on they get up and follow, each after her own moment.
 */
public enum Halt {
    MOVING, WATCH, RING, REST;

    /** 3, 8 and 30 seconds, in ticks. */
    public static final int WATCH_AFTER = 60, RING_AFTER = 160, REST_AFTER = 600;

    /** Where they are, {@code still} ticks after he stopped, with an enemy known or not. */
    public static Halt of(long still, boolean threats) {
        if (still >= REST_AFTER && !threats) return REST;
        if (still >= RING_AFTER) return RING;
        if (still >= WATCH_AFTER) return WATCH;
        return MOVING;
    }

    public boolean halted() {
        return this != MOVING;
    }
}
