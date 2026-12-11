package dev.apoc.mobs.bandit.gun;

import dev.apoc.mobs.bandit.Bandit;
import net.minecraft.world.phys.Vec3;

/**
 * How a bandit works a kind of gun; when it does is {@link dev.apoc.mobs.bandit.Gunhand}'s. One of these serves every gun
 * of its kind: what is of one gun is in its stack, which is in the bandit's main hand throughout. A bandit has ammunition
 * without end, so a gun need not take any from it.
 */
public interface Firearm {
    /** It has been taken in hand, or its bandit has come back into the world with it. */
    default void taken(Bandit by) {}

    /** It is brought up to fire, or let down. */
    default void raise(Bandit by, boolean up) {}

    /** Whether there is a round in it. */
    boolean loaded(Bandit by);

    /**
     * Fires a round along {@code aim} (of length 1), at something {@code distance} blocks off.
     *
     * @return false if it would not go off yet, as between two rounds
     */
    boolean fire(Bandit by, Vec3 aim, double distance);

    /**
     * Reloading it begins.
     *
     * @return how many ticks it takes
     */
    int reload(Bandit by);

    /** Reloading it is done: it is full. */
    void load(Bandit by);
}
