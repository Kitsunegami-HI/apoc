package dev.apoc.mobs.anatomy;

import javax.annotation.Nullable;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Where one hit landed and what kind of blow it was.
 *
 * @param source   the damage it came with (matched by identity between the two damage events of one hit)
 * @param where    the part it struck
 * @param limb     the head, arm or leg, when {@code where} is {@link Where#LIMB}; the head when the core was struck in it,
 *                 which counts for both, and null for a round that strikes the core wherever it lands
 * @param category the kind of blow
 */
public record Hit(DamageSource source, Where where, @Nullable Limb limb, DamageCategory category) {
    public enum Where {
        /** The core: damage ×2, and booked against the core; a blow heavy enough bursts the head round it. */
        CORE,
        /** What is before the core, while it holds ({@link Anatomy.Core#cover}): it takes all of the blow, and the body none. */
        COVER,
        /** The head outside the core, an arm or a leg: booked against that part. */
        LIMB,
        /** The rest of the body (the trunk, a stump): vanilla health only, unless the blow is heavy enough to burst it all. */
        TRUNK,
        /** Nowhere in particular (fire, falls, explosions, magic): vanilla health only. */
        UNAIMED
    }
}
