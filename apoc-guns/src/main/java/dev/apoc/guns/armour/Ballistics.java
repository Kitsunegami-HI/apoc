package dev.apoc.guns.armour;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.GunDamageSourcePart;
import com.tacz.guns.entity.EntityKineticBullet;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.tacz.GunEvents;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.lib.body.BodyPart;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;

/**
 * A bullet against armour (design doc, guns, M3.5 plan). Bullets no longer ask the armour value at all; what covers the
 * part a bullet strikes ({@link BodyPart#struck}, where apoc-medical books it) is asked instead: by its class, worn as it
 * is, against the bullet's penetration ({@link Penetrations}), the bullet gets through or is stopped. Through, it does all
 * its damage; stopped, only a blow of the armour's {@code blunt} share of it, as {@link #BLUNT}. Either way the armour
 * wears, more for one it stopped.
 */
public final class Ballistics {
    /** A bullet the armour stopped: a blow, not a wound. */
    public static final ResourceKey<DamageType> BLUNT = ResourceKey.create(Registries.DAMAGE_TYPE, ApocGuns.id("blunt_impact"));

    private Ballistics() {}

    /** After the gun's own changes to the damage ({@link GunEvents}), and before medical's. */
    public static void listen() {
        Tacz.listen(EventPriority.LOW, EntityHurtByGunEvent.Pre.class, Ballistics::hits);
    }

    private static void hits(EntityHurtByGunEvent.Pre event) {
        if (event.getLogicalSide().isClient() || !(event.getHurtEntity() instanceof LivingEntity target) || !(event.getBullet() instanceof EntityKineticBullet bullet)) return;
        // What TaCZ lets armour reduce goes through it as the rest does: the class is asked instead.
        event.setDamageSource(GunDamageSourcePart.NON_ARMOR_PIERCING, event.getDamageSource(GunDamageSourcePart.ARMOR_PIERCING));
        Optional<Armours.Cover> cover = Armours.covering(target, BodyPart.struck(target, bullet));
        if (cover.isEmpty()) return;
        double penetration = Penetrations.of(bullet.getAmmoId(), GunEvents.round(bullet));
        boolean stopped = target.getRandom().nextDouble() >= Armours.chance(penetration, Armours.effective(cover.get()));
        float damage = event.getBaseAmount();
        Armours.wear(target, cover.get(), damage, stopped);
        if (!stopped) return;
        event.setBaseAmount((float) (damage * cover.get().protection().blunt()));
        event.setHeadshot(false);
        DamageSource blow = new DamageSource(target.registryAccess().holderOrThrow(BLUNT), bullet, event.getAttacker());
        event.setDamageSource(GunDamageSourcePart.NON_ARMOR_PIERCING, blow);
        event.setDamageSource(GunDamageSourcePart.ARMOR_PIERCING, blow);
        target.level().playSound(null, target.getX(), target.getEyeY() - 0.3, target.getZ(), ApocGuns.ARMOUR_STOPPED.get(), SoundSource.PLAYERS, 1.0F,
                0.9F + target.getRandom().nextFloat() * 0.2F);
    }
}
