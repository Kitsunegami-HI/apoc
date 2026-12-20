package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.character.Specialty;
import dev.apoc.lib.service.MedicalApi;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * A companion treating someone of her squad, as her squad's brain has her ({@link Job.Kind#TREAT}; design doc: companions,
 * squad AI, 实际做法：救治): herself where she is (the brain gives her the job only where no enemy it knows of sees her), or
 * another, whom she goes to first. She uses what she carries and nothing else ({@link Carried}): whichever thing apoc-medical
 * says has something to treat on them now (lib's {@code MedicalApi#plan}), crouched, her gun down, its motion on her, for
 * as long as it takes (a medic three quarters as long), and then it is used (lib's {@code MedicalApi#use}) and one of it
 * is gone; when it was the last of its kind, she says her medicine runs low. Cut short (her job taken from her, the patient
 * moving off), nothing is spent; a hit does not cut it short (the lead, 2026-12-19). While she is at another she tends them
 * (lib 1.38.0 {@code MedicalApi#tend}): one down holds on, their clock standing still, as while helped up. One down she
 * treats only for their bleeding, with what stops it ({@code MedicalApi#stopsBleeding}), before they are helped up. Never
 * two on one patient at once ({@link SquadBrain#apply}). Pinned down on her way to another, she stays down and says so.
 *
 * <p>One held (待救, {@link Job.Kind#RESCUE}) she brings round with a surgery kit she carries ({@link #rescue}): apoc-medical's
 * clock, as a player's kit held on her runs it (lib 1.29.0 {@code MedicalApi#rescue}).
 */
final class Care {
    /** How near another she must be to treat them (blocks; apoc-medical's own reach is 3). */
    static final double REACH = 2.2;
    /** How long a medic takes, of what it takes anyone else. */
    static final double MEDIC_PACE = 0.75;
    /** Between one use and the next (ticks). */
    static final int BETWEEN = 10;
    /** How fast she goes to another she is to treat (times her own speed); ticks between new ways there; tries before she gives up. */
    static final double TO_PATIENT = 1.9;
    static final int REPATH = 10, TRIES = 3;
    /** How long her kit may not count on one held before she gives up on it (ticks). */
    static final int RESCUE_STUCK = 40;

    private final CompanionEntity her;
    private @Nullable String jobKey;
    private long pathAt = Long.MIN_VALUE / 2;
    private int fails;
    /** What she is using, from which of her slots, on whom, until when; none: -1. */
    private @Nullable ItemStack using;
    private int slot = -1;
    private @Nullable LivingEntity on;
    private long doneAt = -1, nextAt;
    /** The one held she is bringing round now, and the kind of kit she holds on her; none: null. */
    private @Nullable LivingEntity rescuing;
    private @Nullable ItemStack rescueKit;
    private int stuck;

    Care(CompanionEntity her) {
        this.her = her;
    }

    void tick(Job j, long now) {
        if (!j.key().equals(jobKey)) {
            cancel();
            jobKey = j.key();
            fails = 0;
            pathAt = Long.MIN_VALUE / 2;
        }
        SquadBrain brain = SquadBrains.of(her);
        Entity e = j.about() == null ? null : ((ServerLevel) her.level()).getEntity(j.about());
        if (brain == null || !(e instanceof LivingEntity patient) || !patient.isAlive()) {
            cancel();
            her.getNavigation().stop();
            return;
        }
        her.setGun(Doing.Gun.LOWERED);
        if (patient != her) {
            her.getLookControl().setLookAt(patient, 30, 30);
            if (her.distanceTo(patient) > REACH || !her.hasLineOfSight(patient)) {
                cancel();
                if (brain.fighting() && her.awareness().suppression() >= Fight.PINNED) {
                    // Too much fire to get to them: she stays down and says so (the brain may send another).
                    her.getNavigation().stop();
                    her.setStance(Doing.Stance.CROUCH);
                    her.say(Lines.CANT_REACH);
                    return;
                }
                her.setStance(Doing.Stance.STAND);
                go(j, patient, now);
                return;
            }
        } else {
            float yaw = net.minecraft.util.Mth.approachDegrees(her.getYRot(), j.yaw(), 12);
            her.setYRot(yaw);
            her.yBodyRot = yaw;
        }
        her.getNavigation().stop();
        her.setStance(Doing.Stance.CROUCH);
        if (using == null) {
            if (now >= nextAt) begin(brain, patient, now);
            return;
        }
        // Another has them now (the brain gave them to her): she lets go, nothing spent.
        if (!brain.apply(her, patient)) {
            cancel();
            return;
        }
        if (patient != her) MedicalApi.get().tend(her, patient);
        if (now >= doneAt) finish(brain);
    }

    /**
     * At one held ({@link Job.Kind#RESCUE}): to her (running when sent, at a jog on her own: she is past harm), then kneeling
     * at her, her gun down, the kit's motion on her for its time, and a surgery kit she carries ({@link Carried#kitFor}) held
     * on her each tick (lib 1.29.0 {@code MedicalApi#rescue}) until apoc-medical brings her round: the kit's time, others at
     * it adding up, a charge of the kit spent if she was the first. Pinned down on her way there in a fight, she stays down
     * and says so; with no kit that counts a while, the brain hears she cannot do it.
     */
    void rescue(Job j, long now) {
        if (!j.key().equals(jobKey)) {
            cancel();
            jobKey = j.key();
            fails = 0;
            stuck = 0;
            pathAt = Long.MIN_VALUE / 2;
        }
        SquadBrain brain = SquadBrains.of(her);
        Entity e = j.about() == null ? null : ((ServerLevel) her.level()).getEntity(j.about());
        if (brain == null || !(e instanceof LivingEntity held) || !held.isAlive() || !MedicalApi.get().isHeld(held)) {
            cancel();
            her.getNavigation().stop();
            return;
        }
        her.setGun(Doing.Gun.LOWERED);
        her.getLookControl().setLookAt(held, 30, 30);
        if (her.distanceTo(held) > REACH || !her.hasLineOfSight(held)) {
            cancel();
            if (brain.fighting() && her.awareness().suppression() >= Fight.PINNED) {
                her.getNavigation().stop();
                her.setStance(Doing.Stance.CROUCH);
                her.say(Lines.CANT_REACH);
                return;
            }
            her.setStance(Doing.Stance.STAND);
            go(j, held, now, j.urgent() ? TO_PATIENT : Body.JOG);
            return;
        }
        her.getNavigation().stop();
        her.setStance(Doing.Stance.CROUCH);
        ItemStack kit = Carried.kitFor(her, held);
        MedicalApi.Use use = kit == null ? null : MedicalApi.get().planRescue(her, held, kit);
        if (use == null || !MedicalApi.get().rescue(her, held, kit)) {
            if (++stuck > RESCUE_STUCK) {
                SquadBrains.unreachable(her, j);
                stuck = 0;
            }
            return;
        }
        stuck = 0;
        if (rescuing != held) {
            rescuing = held;
            rescueKit = kit.copyWithCount(1);
            her.act("act_med_" + use.motion(), use.ticks());
        }
    }

    /**
     * Done at one held, brought round or not: what she carries written back (a charge of her kit spent where it lies); her
     * last kit of that kind gone with it, her medicine runs low.
     */
    private void endRescue() {
        LivingEntity was = rescuing;
        ItemStack kind = rescueKit;
        rescuing = null;
        rescueKit = null;
        if (was == null || kind == null) return;
        Carried.flush(her);
        boolean left = Carried.count(her, kind) > 0 || her.getMainHandItem().is(kind.getItem()) || her.getOffhandItem().is(kind.getItem());
        if (!MedicalApi.get().isHeld(was) && !left) her.say(Lines.LOW_MEDS);
    }

    /** On her way to {@code patient}: a new way now and then; with none, after a few tries the brain hears she cannot get there. */
    private void go(Job j, LivingEntity patient, long now) {
        go(j, patient, now, TO_PATIENT);
    }

    /** As {@link #go(Job, LivingEntity, long)}, at {@code speed} (her navigation's speed modifier). */
    private void go(Job j, LivingEntity patient, long now, double speed) {
        var nav = her.getNavigation();
        if (!nav.isDone() && now - pathAt < REPATH) return;
        pathAt = now;
        net.minecraft.world.level.pathfinder.Path path = nav.createPath(patient, 0);
        if (path == null || !path.canReach() && (path.getEndNode() == null || path.getEndNode().distanceTo(patient.blockPosition()) > REACH)) {
            if (++fails >= TRIES) {
                SquadBrains.unreachable(her, j);
                fails = 0;
            }
            if (path == null) return;
        } else {
            fails = 0;
        }
        nav.moveTo(path, speed);
    }

    /**
     * Begins on {@code patient} with the first thing she carries that treats them now, if no one else is at them; on one
     * down, the first that stops their bleeding.
     */
    private void begin(SquadBrain brain, LivingEntity patient, long now) {
        IItemHandler carried = Carried.of(her);
        boolean down = patient != her && SquadBrain.down(patient);
        for (int i = 0; i < carried.getSlots(); i++) {
            ItemStack s = carried.getStackInSlot(i);
            MedicalApi.Use use = s.isEmpty() ? null : MedicalApi.get().plan(her, patient, s);
            if (use == null || down && !MedicalApi.get().stopsBleeding(her, patient, s)) continue;
            if (!brain.apply(her, patient)) return;
            using = s.copyWithCount(1);
            slot = i;
            on = patient;
            int ticks = Math.max(1, (int) Math.round(use.ticks() * (her.persona().specialty() == Specialty.MEDIC ? MEDIC_PACE : 1)));
            doneAt = now + ticks;
            her.act("act_med_" + use.motion(), ticks);
            if (patient != her) her.say(Lines.HEALING_OTHER);
            dev.apoc.companion.speech.Reactions.treated(patient, use.motion());
            return;
        }
    }

    /**
     * Done: what she used is used, if it is still where it was and still treats them; one of it gone, or, of what has
     * charges (a surgery kit), a charge, the last taking it.
     */
    private void finish(SquadBrain brain) {
        LivingEntity patient = on;
        ItemStack kind = using;
        int at = slot;
        reset(brain);
        nextAt = her.level().getGameTime() + BETWEEN;
        if (patient == null || kind == null) return;
        IItemHandler carried = Carried.of(her);
        if (at >= carried.getSlots()) return;
        ItemStack there = carried.getStackInSlot(at);
        if (!ItemStack.isSameItemSameComponents(there, kind) || !MedicalApi.get().use(her, patient, there)) return;
        if (there.isDamageableItem() && there.getDamageValue() + 1 < there.getMaxDamage()) {
            ItemStack worn = there.copy();
            worn.setDamageValue(there.getDamageValue() + 1);
            ((net.neoforged.neoforge.items.IItemHandlerModifiable) carried).setStackInSlot(at, worn);
        } else {
            carried.extractItem(at, 1, false);
        }
        Carried.flush(her);
        if (Carried.count(her, kind) == 0) her.say(Lines.LOW_MEDS);
    }

    /** Stops what she was using, nothing spent; leaves one held she was bringing round. */
    void cancel() {
        reset(SquadBrains.of(her));
        endRescue();
    }

    private void reset(@Nullable SquadBrain brain) {
        if (brain != null && on != null) brain.applied(her, on.getUUID());
        using = null;
        slot = -1;
        on = null;
        doneAt = -1;
    }

    /** Whether she has something under way: a use on someone, or a kit held on one held. A hit does not break it off. */
    boolean busy() {
        return using != null || rescuing != null;
    }

    /** Whom she is putting something on now, as her brain has it too; null for no one. For tests. */
    @Nullable LivingEntity treating() {
        SquadBrain brain = SquadBrains.of(her);
        return using == null || on == null || brain == null || !her.getUUID().equals(brain.applier(on.getUUID())) ? null : on;
    }
}
