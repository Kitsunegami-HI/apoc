package dev.apoc.mobs.anatomy;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.pending.WeaponTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * What kind of blow a hit is (design doc, mobs: slashing severs limbs best, blunt only cripples, piercing takes the most
 * from the core). The damage type decides first, by the lib's tags ({@code #apoc:slashing}, {@code #apoc:piercing},
 * {@code #apoc:blunt}): arrows, tridents and modded bullets have types of their own. Melee is all one vanilla type, so for a
 * blow struck by hand the weapon decides, by item tag. Anything else has no kind.
 */
public enum DamageCategory {
    SLASHING("slashing"),
    PIERCING("piercing"),
    BLUNT("blunt"),
    NONE("none");

    private final String key;

    DamageCategory(String key) {
        this.key = key;
    }

    /** Its name in data files. */
    public String key() {
        return key;
    }

    public static DamageCategory of(DamageSource source) {
        if (source.is(ApocTags.DamageTypes.SLASHING)) return SLASHING;
        if (source.is(ApocTags.DamageTypes.PIERCING)) return PIERCING;
        if (source.is(ApocTags.DamageTypes.BLUNT)) return BLUNT;
        if (source.getDirectEntity() instanceof LivingEntity && source.getDirectEntity() == source.getEntity()) {
            ItemStack weapon = source.getWeaponItem();
            if (weapon != null && !weapon.isEmpty()) {
                if (weapon.is(WeaponTags.SLASHING)) return SLASHING;
                if (weapon.is(WeaponTags.PIERCING)) return PIERCING;
                if (weapon.is(WeaponTags.BLUNT)) return BLUNT;
            }
        }
        return NONE;
    }
}
