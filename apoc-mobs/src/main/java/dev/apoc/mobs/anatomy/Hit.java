package dev.apoc.mobs.anatomy;

import javax.annotation.Nullable;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Where one hit landed and what kind of blow it was.
 *
 * @param source   the damage it came with (matched by identity between the two damage events of one hit)
 * @param where    the part it struck
 * @param limb     the head, arm or leg, when {@code where} is {@link Where#LIMB}
 * @param category the kind of blow
 */
public record Hit(DamageSource source, Where where, @Nullable Limb limb, DamageCategory category) {
    public enum Where {
        /** The core: damage ×2, and booked against the core. */
        CORE,
        /** The head outside the core, an arm or a leg: booked against that part. */
        LIMB,
        /** The rest of the body (the trunk, a stump): vanilla health only, unless the blow is heavy enough to burst it all. */
        TRUNK,
        /** Nowhere in particular (fire, falls, explosions, magic): vanilla health only. */
        UNAIMED
    }
}
