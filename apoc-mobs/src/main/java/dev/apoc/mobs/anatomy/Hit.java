package dev.apoc.mobs.anatomy;

import javax.annotation.Nullable;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Where one hit landed and what kind of blow it was.
 *
 * @param source   the damage it came with (matched by identity between the two damage events of one hit)
 * @param where    the part it struck
 * @param limb     the limb, when {@code where} is {@link Where#LIMB}
 * @param category the kind of blow
 */
public record Hit(DamageSource source, Where where, @Nullable Limb limb, DamageCategory category) {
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
