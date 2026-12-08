package dev.apoc.medical.injury;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.MedicalTags;
import java.util.EnumSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * What kind of hit a hit is: a cut, a stab, a blunt blow or a bite (the lib's damage kinds). Every melee hit is
 * vanilla's {@code player_attack} or {@code mob_attack} whatever struck, so for melee the damage type cannot tell. A
 * hit is melee when what struck is the attacker itself; for those, in order, the first that says anything decides:
 *
 * <ol>
 *   <li>the weapon, by the lib's item tags ({@code #apoc:slashing}, {@code #apoc:piercing}, {@code #apoc:blunt} on
 *       items, since lib 1.1.0);</li>
 *   <li>the attacker, by apoc-medical's entity type tags ({@code #apoc_medical:attackers/*}: the infected and zombies
 *       bite, golems strike blunt);</li>
 *   <li>the damage type, by the lib's damage kind tags (a mod's own melee damage type);</li>
 *   <li>otherwise blunt: a bare fist, or something that is not a weapon.</li>
 * </ol>
 *
 * Anything else (projectiles, explosions, falls) goes by the damage type's kind tags alone. The vanilla melee damage
 * types stay out of the shared damage kind tags, or every melee hit would count as that kind for every mod reading them.
 */
public final class HitKinds {
    public enum Kind {
        SLASHING(ApocTags.DamageTypes.SLASHING, ApocTags.Items.SLASHING, MedicalTags.SLASHING_ATTACKERS),
        PIERCING(ApocTags.DamageTypes.PIERCING, ApocTags.Items.PIERCING, MedicalTags.PIERCING_ATTACKERS),
        BLUNT(ApocTags.DamageTypes.BLUNT, ApocTags.Items.BLUNT, MedicalTags.BLUNT_ATTACKERS),
        BITE(ApocTags.DamageTypes.BITE, null, MedicalTags.BITING_ATTACKERS);

        final TagKey<DamageType> damage;
        final @Nullable TagKey<Item> weapons;
        final TagKey<EntityType<?>> attackers;

        Kind(TagKey<DamageType> damage, @Nullable TagKey<Item> weapons, TagKey<EntityType<?>> attackers) {
            this.damage = damage;
            this.weapons = weapons;
            this.attackers = attackers;
        }

        /** The lib's damage kind tag that names this kind, as injury data writes it ({@code #apoc:slashing}). */
        public TagKey<DamageType> tag() {
            return damage;
        }

        static @Nullable Kind byTag(ResourceLocation id) {
            for (Kind k : values()) if (k.damage.location().equals(id)) return k;
            return null;
        }
    }

    private HitKinds() {}

    /** The kinds {@code source} counts as; empty for none (a fall, fire). */
    public static Set<Kind> of(DamageSource source) {
        Set<Kind> kinds = EnumSet.noneOf(Kind.class);
        Entity attacker = source.getEntity();
        boolean melee = attacker instanceof LivingEntity && source.getDirectEntity() == attacker;
        if (melee) {
            ItemStack weapon = source.getWeaponItem();
            if (weapon != null && !weapon.isEmpty()) {
                for (Kind k : Kind.values()) if (k.weapons != null && weapon.is(k.weapons)) kinds.add(k);
                if (!kinds.isEmpty()) return kinds;
            }
            for (Kind k : Kind.values()) if (attacker.getType().is(k.attackers)) kinds.add(k);
            if (!kinds.isEmpty()) return kinds;
        }
        for (Kind k : Kind.values()) if (source.is(k.damage)) kinds.add(k);
        if (kinds.isEmpty() && melee) kinds.add(Kind.BLUNT);
        return kinds;
    }
}
