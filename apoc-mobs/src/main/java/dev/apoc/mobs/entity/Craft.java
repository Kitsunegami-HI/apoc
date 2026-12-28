package dev.apoc.mobs.entity;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * A boat, as those of the water know one: they hang on to its side, it is slower for it, and they claw whoever is aboard.
 * The game's own ({@link WaterInfected#BOATS}) are one kind of it; another comes in here.
 */
public interface Craft {
    /** At how many places of it one of them can be, a side each: {@link #side}. */
    int SIDES = 3;

    /** What of the level it is. */
    Entity entity();

    /** Whom one that hangs on to it can get at. */
    List<LivingEntity> aboard();

    /** Where one hangs on to it, its feet, at the side {@code side} of {@link #SIDES}. */
    Vec3 side(int side);

    /** One of them holds it: said in every tick in which it does, on either side. */
    void hold();

    /** How many do. */
    int holders();

    /** {@code e} as a boat; null if it is none. */
    static @Nullable Craft of(Entity e) {
        return e.getType().is(WaterInfected.BOATS) ? new GameBoat(e) : null;
    }

    /** The boat {@code e} is aboard of; null if of none. */
    static @Nullable Craft under(Entity e) {
        return e.getVehicle() == null ? null : of(e.getVehicle());
    }

    /** One of the game's, which one sits in. Whoever rows it is told by his own client how far it gets ({@link Held#drag}). */
    record GameBoat(Entity entity) implements Craft {
        @Override
        public List<LivingEntity> aboard() {
            return entity.getPassengers().stream().filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast).toList();
        }

        /** To port, to starboard, astern. */
        @Override
        public Vec3 side(int side) {
            double off = entity.getBbWidth() / 2 + 0.3;
            return entity.position().add(new Vec3(side == 0 ? off : side == 1 ? -off : 0, -1.15, side == 2 ? -off : 0).yRot(-entity.getYRot() * Mth.DEG_TO_RAD));
        }

        @Override
        public void hold() {
            Held.grip(entity);
        }

        @Override
        public int holders() {
            return Held.holders(entity);
        }
    }
}
