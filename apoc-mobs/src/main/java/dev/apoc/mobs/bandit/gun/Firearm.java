package dev.apoc.mobs.bandit.gun;

import dev.apoc.mobs.bandit.gun.SniperShots;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * How a bandit works a kind of gun; when it does is {@link dev.apoc.mobs.bandit.Gunhand}'s. One of these serves every gun
 * of its kind: what is of one gun is in its stack, which is in the bandit's main hand throughout. A bandit has ammunition
 * without end, so a gun need not take any from it. Who carries their own (a companion) loads from what they carry
 * instead ({@link #load(Mob, IItemHandler)}).
 */
public interface Firearm {
    /** It has been taken in hand, or its bandit has come back into the world with it. */
    default void taken(Mob by) {}

    /** It is brought up to fire, or let down. */
    default void raise(Mob by, boolean up) {}

    /** Work a manual action between shots, as soon as the gun allows it. */
    default void cycle(Mob by) {}

    /** A finite load, including the chamber. */
    default void load(Mob by, int rounds) {}

    /** Whether it can keep firing as long as the trigger is held. */
    default boolean automatic(Mob by) {
        return false;
    }

    default boolean shotgun(Mob by) {
        return false;
    }

    /** Whether there is a round in it. */
    boolean loaded(Mob by);

    /**
     * Fires a round along {@code aim} (of length 1), at something {@code distance} blocks off.
     *
     * @return false if it would not go off yet, as between two rounds
     */
    boolean fire(Mob by, Vec3 aim, double distance);

    /**
     * Fires an instant-hit (hitscan) shot from {@code from} towards {@code targetPoint} at {@code foe}. When
     * {@code warning} is true, the shot deliberately passes beside {@code foe} for zero damage.
     */
    default boolean fireInstant(Mob by, Vec3 from, Vec3 targetPoint, LivingEntity foe, float damage, boolean warning) {
        Vec3 aimAt = warning ? SniperShots.missPoint(from, targetPoint, foe, by.getRandom()) : targetPoint;
        if (!fire(by, aimAt.subtract(from).normalize(), from.distanceTo(aimAt))) return false;
        if (by.level() instanceof ServerLevel level) {
            for (Projectile p : level.getEntitiesOfClass(Projectile.class, by.getBoundingBox().inflate(3),
                    e -> e.tickCount == 0 && e.getOwner() == by)) {
                p.discard();
            }
            SniperShots.resolveRay(level, by, from, aimAt, damage, warning);
        }
        return true;
    }

    /**
     * Reloading it begins.
     *
     * @return how many ticks it takes
     */
    int reload(Mob by);

    /** Reloading it is done: it is full. */
    void load(Mob by);

    /**
     * Reloading it is done, from what its bearer carries: as many rounds as it has room for and {@code from} holds are taken
     * out of {@code from} and go into it. How many went in; none for a gun that takes no rounds that are items.
     */
    default int load(Mob by, IItemHandler from) {
        return 0;
    }

    /** Whether {@code from} holds a round for it. */
    default boolean hasRounds(Mob by, IItemHandler from) {
        return false;
    }

    /** How many reloads one of its bandit's magazines makes: one for a gun, more for what is loaded a round at a time. */
    default int loadsPerMagazine() {
        return 1;
    }

    /** How many rounds a magazine of it holds: its full load, or as many as a magazine's reloads put in a round at a time. */
    default int magazineRounds(Mob by) {
        return loadsPerMagazine();
    }

    /** {@code rounds} for it, as items, for its bandit to leave dead; none if it takes none that are. */
    default List<ItemStack> ammo(Mob by, int rounds) {
        return List.of();
    }
}
