package dev.apoc.guns.armour;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.GunDamageSourcePart;
import com.tacz.guns.entity.EntityKineticBullet;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.tacz.GunEvents;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.lib.body.BodyPart;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * A bullet against armour (design doc, guns, M3.5). Bullets ({@code #tacz:bullets}) no longer ask the armour value at all;
 * what covers the part a bullet strikes ({@link BodyPart#struck}, where apoc-medical books it) is asked instead: by its
 * class, worn as it is, against the bullet's penetration ({@link Penetrations}), the bullet gets through or is stopped.
 * Through, it does all its damage; stopped, only a blow of the armour's {@code blunt} share of it, as {@link #BLUNT}. A
 * raised shield blocks what it blocked before (the half of a bullet that is not armour-piercing): that half stays as it
 * was, for the shield, and only what gets past the shield meets the armour. The armour wears, more for one it stopped,
 * once the hit has landed on the body: a hit that is refused (no PvP, say), or that the shield takes, wears nothing.
 */
public final class Ballistics {
    /** A bullet the armour stopped: a blow, not a wound. */
    public static final ResourceKey<DamageType> BLUNT = ResourceKey.create(Registries.DAMAGE_TYPE, ApocGuns.id("blunt_impact"));
    public static final TagKey<DamageType> BULLETS = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("tacz", "bullets"));

    /**
     * What a bullet did to the armour of what it struck, till the hit lands: by the two damage sources the hit comes as,
     * those very ones (a blast from the same bullet, or anything else, does not count).
     */
    private record Pending(LivingEntity target, Armours.Cover cover, float damage, boolean stopped, DamageSource plain, DamageSource piercing) {
        boolean of(DamageSource source, LivingEntity entity) {
            return target == entity && (source == plain || source == piercing);
        }
    }

    /**
     * The last hit's. TaCZ asks before a hit and then deals its two halves straight away, on the server thread, so one is
     * enough: a hit that never lands is forgotten at the next.
     */
    private static @Nullable Pending last;

    private Ballistics() {}

    /** After the gun's own changes to the damage ({@link GunEvents}). */
    public static void listen() {
        Tacz.listen(EventPriority.LOW, EntityHurtByGunEvent.Pre.class, Ballistics::hits);
        // After apoc-medical's, which works out the armour of each part: for bullets there is none.
        Tacz.listen(EventPriority.LOW, LivingIncomingDamageEvent.class, Ballistics::incoming);
        Tacz.listen(EventPriority.NORMAL, LivingDamageEvent.Post.class, Ballistics::landed);
    }

    private static void hits(EntityHurtByGunEvent.Pre event) {
        if (event.getLogicalSide().isClient() || !(whole(event.getHurtEntity()) instanceof LivingEntity target) || !(event.getBullet() instanceof EntityKineticBullet bullet)) return;
        DamageSource plain = event.getDamageSource(GunDamageSourcePart.NON_ARMOR_PIERCING);
        // TaCZ makes some hits something else (magic on endermen, that they do not dodge): those are not bullets to armour.
        if (!plain.is(BULLETS)) return;
        Optional<Armours.Cover> cover = Armours.covering(target, BodyPart.struck(target, bullet));
        if (cover.isEmpty()) return;
        double penetration = Penetrations.of(bullet.getAmmoId(), GunEvents.round(bullet));
        boolean stopped = target.getRandom().nextDouble() >= Armours.chance(penetration, Armours.effective(cover.get()));
        float damage = event.getBaseAmount();
        if (stopped) {
            event.setBaseAmount((float) (damage * cover.get().protection().blunt()));
            event.setHeadshot(false);
            DamageSource blow = new DamageSource(target.registryAccess().holderOrThrow(BLUNT), bullet, event.getAttacker());
            // What a raised shield blocks it still blocks, as it was: the blow (which no shield stops) is what gets past it.
            if (!target.isDamageSourceBlocked(plain)) event.setDamageSource(GunDamageSourcePart.NON_ARMOR_PIERCING, blow);
            event.setDamageSource(GunDamageSourcePart.ARMOR_PIERCING, blow);
        }
        DamageSource first = event.getDamageSource(GunDamageSourcePart.NON_ARMOR_PIERCING), second = event.getDamageSource(GunDamageSourcePart.ARMOR_PIERCING);
        last = new Pending(target, cover.get(), damage, stopped, first, second);
    }

    /** Whose {@code struck} is, struck in a piece of its body (an infected lying there: it wears its armour, not its leg); else {@code struck}. */
    private static Entity whole(Entity struck) {
        return struck instanceof PartEntity<?> part ? part.getParent() : struck;
    }

    /** The armour value takes nothing off a bullet: its class has been asked instead. Vanilla armour still wears as vanilla's does. */
    private static void incoming(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (source.is(BULLETS) && !source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> 0);
        }
    }

    /** The hit has landed on the body: the armour it was on wears, once for the bullet's two halves; a stopped one rings. */
    private static void landed(LivingDamageEvent.Post event) {
        Pending pending = last;
        if (pending == null || !pending.of(event.getSource(), event.getEntity())) return;
        if (event.getNewDamage() <= 0 && event.getBlockedDamage() > 0) return; // that half the shield took; the other may land
        last = null;
        LivingEntity target = pending.target();
        Armours.wear(target, pending.cover(), pending.damage(), pending.stopped());
        if (pending.stopped()) {
            target.level().playSound(null, target.getX(), target.getEyeY() - 0.3, target.getZ(), ApocGuns.ARMOUR_STOPPED.get(), SoundSource.PLAYERS, 1.0F,
                    0.9F + target.getRandom().nextFloat() * 0.2F);
        }
    }
}
