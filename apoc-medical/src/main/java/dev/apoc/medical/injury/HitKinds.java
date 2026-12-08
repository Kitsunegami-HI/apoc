package dev.apoc.medical.injury;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.pending.WeaponTags;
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
 * What kind of hit a hit is: a cut, a stab, a blunt blow or a bite (the lib's damage kind tags). Most melee damage is
 * vanilla's {@code player_attack} or {@code mob_attack} whatever struck, so the damage type alone cannot tell (#7). In
 * order, the first that says anything decides:
 *
 * <ol>
 *   <li>the weapon of a melee hit, by item tag ({@code #apoc_medical:weapons/*} until the lib's own, #52);</li>
 *   <li>the attacker of a melee hit, by entity type tag ({@code #apoc_medical:attackers/*}; the infected bite);</li>
 *   <li>the damage type, by the lib's damage kind tags ({@code #apoc:slashing} and so on).</li>
 * </ol>
 *
 * A hit is melee when what struck is the attacker itself. Projectiles and everything else go by their damage type.
 */
public final class HitKinds {
    public enum Kind {
        SLASHING(ApocTags.DamageTypes.SLASHING, WeaponTags.SLASHING, MedicalTags.SLASHING_ATTACKERS),
        PIERCING(ApocTags.DamageTypes.PIERCING, WeaponTags.PIERCING, MedicalTags.PIERCING_ATTACKERS),
        BLUNT(ApocTags.DamageTypes.BLUNT, WeaponTags.BLUNT, MedicalTags.BLUNT_ATTACKERS),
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

    /** The kinds {@code source} counts as; empty for none. */
    public static Set<Kind> of(DamageSource source) {
        Set<Kind> kinds = EnumSet.noneOf(Kind.class);
        Entity attacker = source.getEntity();
        if (attacker instanceof LivingEntity && source.getDirectEntity() == attacker) {
            ItemStack weapon = source.getWeaponItem();
            if (weapon != null && !weapon.isEmpty()) {
                for (Kind k : Kind.values()) if (k.weapons != null && weapon.is(k.weapons)) kinds.add(k);
                if (!kinds.isEmpty()) return kinds;
            }
            for (Kind k : Kind.values()) if (attacker.getType().is(k.attackers)) kinds.add(k);
            if (!kinds.isEmpty()) return kinds;
        }
        for (Kind k : Kind.values()) if (source.is(k.damage)) kinds.add(k);
        return kinds;
    }
}
