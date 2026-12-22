package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The cabin of a craft people walk into and sit down in as it stands (the ark's ferry, at its berth or on a pad): for
 * those who go where a player goes, to come aboard after him and take a place. Provided by apoc-ark; without it there is
 * no such craft. On the server. Lib 1.45.0.
 */
public interface CraftCabin {
    /** Whether {@code who} is in a craft that stands: in its cabin, wherever there. */
    boolean aboard(Entity who);

    /**
     * Where one who follows {@code leader} walks to in the craft he is aboard to take a place ({@link #takePlace}): beside
     * the first that is free. Empty if he is aboard none, it is about to leave or nothing is free.
     */
    Optional<Vec3> placeWith(Entity leader);

    /**
     * {@code follower} takes a free place beside them in the craft {@code leader} is aboard: they sit, or stand once the
     * benches are full (riding it as vanilla has it), until they get off ({@link Entity#stopRiding}) or the craft leaves
     * without them. False if there is none.
     */
    boolean takePlace(Entity leader, Entity follower);

    /** Whether {@code who} has a place in a craft ({@link #takePlace}). */
    boolean placed(Entity who);

    /** Whether {@code who} has a place in the craft {@code leader} is aboard, as it stands. */
    boolean placedWith(Entity leader, Entity who);

    /** Whether {@code who} is being taken along in their place: until they are there they stay in it, and nothing hurts them. */
    boolean takenAlong(Entity who);

    CraftCabin ABSENT = new CraftCabin() {
        @Override
        public boolean aboard(Entity who) {
            return false;
        }

        @Override
        public Optional<Vec3> placeWith(Entity leader) {
            return Optional.empty();
        }

        @Override
        public boolean takePlace(Entity leader, Entity follower) {
            return false;
        }

        @Override
        public boolean placed(Entity who) {
            return false;
        }

        @Override
        public boolean placedWith(Entity leader, Entity who) {
            return false;
        }

        @Override
        public boolean takenAlong(Entity who) {
            return false;
        }
    };
    ServiceKey<CraftCabin> KEY = new ServiceKey<>(ApocLib.id("craft_cabin"), CraftCabin.class, ABSENT);

    static CraftCabin get() {
        return ApocServices.get(KEY);
    }
}
