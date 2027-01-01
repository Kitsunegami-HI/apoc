package dev.apoc.mobs.anatomy;

import dev.apoc.lib.body.Severing;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.Ray;
import dev.apoc.mobs.entity.WreckMimic;
import dev.apoc.mobs.kind.Strain;
import dev.apoc.mobs.threat.FarEnd;
import javax.annotation.Nullable;
import net.minecraft.tags.DamageTypeTags;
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
 *   <li>Damage (after armour, what will actually come off): book it against the core or the part it struck. A core that
 *       empties shatters, a head may come off or burst, a heavy enough blow to the trunk bursts the whole body; the hit
 *       becomes enough to kill, through vanilla, so drops, kill credit and statistics stay as they are.</li>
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
        Hit hit = land(target, anatomy, state, event.getSource());
        if (hit != null && hit.where() == Hit.Where.CORE && state.cover(anatomy) > 0 && !goesThrough(event.getSource())) {
            hit = new Hit(hit.source(), Hit.Where.COVER, null, hit.category());
        }
        state.pending = hit;
        if (hit != null && hit.where() == Hit.Where.CORE) event.setAmount(event.getAmount() * anatomy.core().multiplier());
    }

    /** Whether what is before a core does not stop it: what of a round armour does not stop either, and what strikes the core wherever it lands. */
    private static boolean goesThrough(DamageSource source) {
        return source.is(HitLocator.STRIKES_CORE) || source.is(HitLocator.STRUCK) && source.is(DamageTypeTags.BYPASSES_ARMOR);
    }

    /** Where {@code source} strikes {@code target}, and which blow it is of; null once its body has burst, or its core shattered by another blow. */
    private static @Nullable Hit land(LivingEntity target, Anatomy anatomy, AnatomyState state, DamageSource source) {
        if (state.burst()) return null;
        Entity round = source.is(HitLocator.STRUCK) ? source.getDirectEntity() : null;
        long now = target.level().getGameTime();
        int by = round == null ? 0 : by(source, round);
        if (round == null || state.blow == null || !state.blow.is(by, now - round.tickCount)) {
            if (state.shattered()) return null;
            state.blow = new AnatomyState.Blow(by, round == null ? -1 : now - round.tickCount);
        }
        if (round != null && state.last != null && state.last.id() == round.getId() && state.last.at() == now) {
            // Guns deal what of a round goes through armour as a hit of its own. It lands where the first did, whatever
            // that did to the body.
            return new Hit(source, state.last.where(), state.last.limb(), DamageCategory.of(source));
        }
        Hit hit = HitLocator.locate(target, anatomy, state, source);
        state.last = round == null ? null : new AnatomyState.Round(round.getId(), now, hit.where(), hit.limb());
        state.rang = false;
        return hit;
    }

    /** Whose shot {@code round} is, so that its pellets are known for one: the shooter's, or its own if nobody shot it. */
    private static int by(DamageSource source, Entity round) {
        return (source.getEntity() != null ? source.getEntity() : round).getId();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void damage(LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide()) return;
        if (target instanceof WreckMimic car) {
            event.setNewDamage(car.bookTendril(event.getSource(), event.getNewDamage()));
            return;
        }
        Anatomy anatomy = Anatomies.of(target.getType());
        if (anatomy == null || !target.hasData(Anatomies.STATE)) return;
        AnatomyState state = Anatomies.state(target);
        Hit hit = state.pending;
        state.pending = null;
        if (hit == null || hit.source() != event.getSource()) return;
        float damage = event.getNewDamage();
        if (!(damage > 0)) return;
        if (hit.where() == Hit.Where.COVER) {
            state.strikeCover(damage);
            Feedback.cover(target, anatomy, state.cover(anatomy) <= 0);
            if (target instanceof Infected infected) infected.anatomyChanged(anatomy, state, hit);
            event.setNewDamage(0);
            return;
        }
        if (target instanceof Ray ray && hit.where() == Hit.Where.TRUNK) {
            event.setNewDamage(ray.bookWing(event.getSource(), damage));
            return;
        }
        if (book(target, anatomy, state, hit, damage)) {
            // The blow kills, as vanilla damage from the same source.
            event.setNewDamage(Math.max(damage, target.getHealth() + target.getAbsorptionAmount()));
        }
    }

    /**
     * {@code target} is struck though it is dead already, which vanilla stops at once. If this is more of the very shot that
     * killed it (its other pellets, what of it goes through armour), all of that shot counts together: it may burst what
     * the first of it only took off or killed.
     */
    public static void struckDead(LivingEntity target, DamageSource source, float amount) {
        if (target.level().isClientSide() || !(amount > 0) || !source.is(HitLocator.STRUCK) || source.getDirectEntity() == null) return;
        Anatomy anatomy = Anatomies.of(target.getType());
        if (anatomy == null || !target.hasData(Anatomies.STATE)) return;
        AnatomyState state = Anatomies.state(target);
        Entity round = source.getDirectEntity();
        if (state.blow == null || !state.blow.is(by(source, round), target.level().getGameTime() - round.tickCount)) return;
        Hit hit = land(target, anatomy, state, source);
        if (hit != null) book(target, anatomy, state, hit, hit.where() == Hit.Where.CORE ? amount * anatomy.core().multiplier() : amount);
    }

    /** What {@code target}'s strain makes of the weight it takes to sever a part of it, or to burst it: brittle with frost, rotten through. */
    private static float severs(LivingEntity target) {
        Strain strain = target instanceof Infected infected ? infected.strain() : null;
        return strain == null ? 1 : strain.sever();
    }

    private static float bursts(LivingEntity target) {
        Strain strain = target instanceof Infected infected ? infected.strain() : null;
        return strain == null ? 1 : strain.burst();
    }

    /** Bursts all of {@code target}, as a blow to its trunk may: it went off. That does not take it away. */
    public static void burst(Infected target) {
        Anatomy anatomy = Anatomies.of(target.getType());
        if (anatomy == null) return;
        AnatomyState state = Anatomies.state(target);
        Feedback.lost(target, state.limbBits());
        state.setBurst();
        target.anatomyChanged(anatomy, state, null);
    }

    /** Books {@code damage} from {@code hit}. Returns whether it kills, whatever is left of vanilla's health. */
    static boolean book(LivingEntity target, Anatomy anatomy, AnatomyState state, Hit hit, float damage) {
        boolean kills = false;
        int before = state.limbBits();
        switch (hit.where()) {
            case CORE -> {
                if (!state.shattered()) {
                    // Far out its core is harder to break, which changes nothing of how it is booked or shown.
                    float hard = target instanceof Infected infected ? FarEnd.core(infected.peril()) : 1;
                    float left = state.core(anatomy) - damage * anatomy.coreFactors().of(hit.category()) / hard;
                    state.setCore(left);
                    if (left <= 0) {
                        state.setShattered();
                        kills = true;
                    }
                    if (kills || !state.rang) Feedback.core(target, anatomy, kills);
                    state.rang = true;
                }
                if (hit.limb() == Limb.HEAD) {
                    // It is the head's too, by its weight alone: what the weapon does, without the core's share on top.
                    Anatomy.Part head = anatomy.limbs().orElseThrow().head();
                    float weight = state.blow.add(Limb.HEAD, damage / anatomy.core().multiplier() * Severing.of(hit.source())) / head.health();
                    if (weight >= head.burst() * bursts(target)) {
                        state.setLimb(Limb.HEAD, Limb.State.BURST);
                        kills = true;
                    }
                }
            }
            case LIMB -> {
                Limb limb = hit.limb();
                Anatomy.Part part = anatomy.limbs().orElseThrow().part(limb);
                // Damage over health, as the thresholds are given: 6 of 10 is 0.6 to the last bit.
                float weight = state.blow.add(limb, damage * Severing.of(hit.source())) / part.health();
                float left = state.limbHealth(anatomy, limb) - damage * anatomy.limbFactors().of(hit.category());
                state.setLimbHealth(limb, left);
                Limb.State was = state.limb(limb);
                Limb.State now = was == Limb.State.BURST || weight >= part.burst() * bursts(target) ? Limb.State.BURST
                        : left > 0 ? was
                        : weight >= part.sever() * severs(target) ? Limb.State.SEVERED : Limb.State.CRIPPLED;
                state.setLimb(limb, now);
                kills = limb == Limb.HEAD && now.gone();
            }
            case TRUNK -> {
                if (anatomy.limbs().isEmpty()) return false;
                float weight = state.blow.add(null, damage * Severing.of(hit.source())) / target.getMaxHealth();
                if (weight < anatomy.limbs().get().trunkBurst() * bursts(target)) return false;
                state.setBurst();
                kills = true;
            }
            default -> {
                return false;
            }
        }
        if (state.limbBits() != before) Feedback.lost(target, before);
        if (target instanceof Infected infected) infected.anatomyChanged(anatomy, state, hit);
        if (target instanceof Ray ray) ray.coreLeft(state.core(anatomy) / anatomy.core().health());
        return kills;
    }
}
