package dev.apoc.mobs.anatomy;

import javax.annotation.Nullable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

/**
 * Where one hit landed and what kind of blow it was.
 *
 * @param source   the damage it came with (matched by identity between the two damage events of one hit)
 * @param where    the part it struck
 * @param limb     the limb, when {@code where} is {@link Where#LIMB}
 * @param category the kind of blow
 * @param rest     whether it is the rest of one that has landed already: guns deal what of a round goes through armour as
 *                 a hit of its own
 */
public record Hit(DamageSource source, Where where, @Nullable Limb limb, DamageCategory category, boolean rest) {
    public Hit(DamageSource source, Where where, @Nullable Limb limb, DamageCategory category) {
        this(source, where, limb, category, false);
    }

    /** {@code more} as the rest of this one, landing where it did; null if it is not of the same arrow or bullet. */
    @Nullable Hit rest(DamageSource more) {
        Entity round = source.getDirectEntity();
        if (round == null || round != more.getDirectEntity() || !source.is(HitLocator.STRUCK) || !more.is(HitLocator.STRUCK)) return null;
        return new Hit(more, where, limb, DamageCategory.of(more), true);
    }

    public enum Where {
        /** The core: damage ×2, and booked against the core. */
        CORE,
        /** An arm or a leg: booked against that limb. */
        LIMB,
        /** The rest of the body (the trunk, the head outside the core, a stump): vanilla health only. */
        TRUNK,
        /** Nowhere in particular (fire, falls, explosions, magic): vanilla health only. */
        UNAIMED
    }
}
