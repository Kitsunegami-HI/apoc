package dev.apoc.mobs.anatomy;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Infected;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Books hits on anatomical entities beside vanilla health, which alone still decides death (design doc, mobs). Two steps
 * per hit:
 *
 * <ol>
 *   <li>Incoming damage (before armour and the half-second of invulnerability): where it landed; a core hit's damage is
 *       doubled here, so the doubled amount is what vanilla weighs against the last hit.</li>
 *   <li>Damage (after armour, what will actually come off): book it against the core or limb. A core that empties
 *       shatters, and the hit becomes enough to kill, through vanilla, so drops, kill credit and statistics stay as
 *       they are.</li>
 * </ol>
 *
 * Low priorities, to see what other mods leave of the amount.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class AnatomyEvents {
    private AnatomyEvents() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    static void incoming(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide()) return;
        Anatomy anatomy = Anatomies.of(target.getType());
        if (anatomy == null) return;
        AnatomyState state = Anatomies.state(target);
        if (state.shattered()) {
            state.pending = null;
            return;
        }
        DamageSource source = event.getSource();
        Entity round = source.is(HitLocator.STRUCK) ? source.getDirectEntity() : null;
        long now = target.level().getGameTime();
        Hit hit;
        if (round != null && state.last != null && state.last.id() == round.getId() && state.last.at() == now) {
            // Guns deal what of a round goes through armour as a hit of its own. It lands where the first did, though that
            // woke the infected and it is on its feet now.
            hit = new Hit(source, state.last.where(), state.last.limb(), DamageCategory.of(source));
        } else {
            hit = HitLocator.locate(target, anatomy, state, source);
            state.last = round == null ? null : new AnatomyState.Round(round.getId(), now, hit.where(), hit.limb());
            state.rang = false;
        }
        state.pending = hit;
        if (hit.where() == Hit.Where.CORE) event.setAmount(event.getAmount() * anatomy.core().multiplier());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void damage(LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide()) return;
        Anatomy anatomy = Anatomies.of(target.getType());
        if (anatomy == null || !target.hasData(Anatomies.STATE)) return;
        AnatomyState state = Anatomies.state(target);
        Hit hit = state.pending;
        state.pending = null;
        if (hit == null || hit.source() != event.getSource()) return;
        float damage = event.getNewDamage();
        if (!(damage > 0)) return;
        if (book(target, anatomy, state, hit, damage)) {
            // Shattered: the blow kills, as vanilla damage from the same source.
            event.setNewDamage(Math.max(damage, target.getHealth() + target.getAbsorptionAmount()));
        }
    }

    /**
     * Books {@code damage} from {@code hit}. Returns whether the core shattered. A limb that empties is severed by a blade
     * and crippled by anything else; a crippled limb has nothing left, so the next blade takes it off.
     */
    static boolean book(LivingEntity target, Anatomy anatomy, AnatomyState state, Hit hit, float damage) {
        boolean shattered = false;
        switch (hit.where()) {
            case CORE -> {
                float left = state.core(anatomy) - damage * anatomy.coreFactors().of(hit.category());
                state.setCore(left);
                if (left <= 0) {
                    state.setShattered();
                    shattered = true;
                }
                if (shattered || !state.rang) Feedback.core(target, anatomy, shattered);
                state.rang = true;
            }
            case LIMB -> {
                Limb limb = hit.limb();
                if (state.limb(limb) == Limb.State.SEVERED) return false; // by the first of the same round
                float left = state.limbHealth(anatomy, limb) - damage * anatomy.limbFactors().of(hit.category());
                state.setLimbHealth(limb, left);
                if (left <= 0) {
                    if (hit.category() == DamageCategory.SLASHING) {
                        state.setLimb(limb, Limb.State.SEVERED);
                        Feedback.severed(target, limb);
                    } else if (state.limb(limb) == Limb.State.INTACT) {
                        state.setLimb(limb, Limb.State.CRIPPLED);
                    }
                }
            }
            default -> {
                return false;
            }
        }
        if (target instanceof Infected infected) infected.anatomyChanged(anatomy, state, hit);
        return shattered;
    }
}
