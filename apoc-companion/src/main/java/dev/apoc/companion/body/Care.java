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
 * moving off), nothing is spent. Never two on one patient at once ({@link SquadBrain#apply}). Pinned down on her way to
 * another, she stays down and says so.
 */
final class Care {
    /** How near another she must be to treat them (blocks; apoc-medical's own reach is 3). */
    static final double REACH = 2.2;
    /** How long a medic takes, of what it takes anyone else. */
    static final double MEDIC_PACE = 0.75;
    /** Between one use and the next (ticks). */
    static final int BETWEEN = 10;
    /**
     * How fast she goes to another she is to treat: running, as fast as a sprinting player ({@link Body#RUN}; 1.9 times her
     * speed was 9.7 blocks a second); ticks between new ways there; tries before she gives up.
     */
    static final double TO_PATIENT = Body.RUN;
    static final int REPATH = 10, TRIES = 3;

    private final CompanionEntity her;
    private @Nullable String jobKey;
    private long pathAt = Long.MIN_VALUE / 2;
    private int fails;
    /** What she is using, from which of her slots, on whom, until when; none: -1. */
    private @Nullable ItemStack using;
    private int slot = -1;
    private @Nullable LivingEntity on;
    private long doneAt = -1, nextAt;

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
        if (now >= doneAt) finish(brain);
    }

    /** On her way to {@code patient}: a new way now and then; with none, after a few tries the brain hears she cannot get there. */
    private void go(Job j, LivingEntity patient, long now) {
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
        nav.moveTo(path, TO_PATIENT);
    }

    /** Begins on {@code patient} with the first thing she carries that treats them now, if no one else is at them. */
    private void begin(SquadBrain brain, LivingEntity patient, long now) {
        IItemHandler carried = Carried.of(her);
        for (int i = 0; i < carried.getSlots(); i++) {
            ItemStack s = carried.getStackInSlot(i);
            MedicalApi.Use use = s.isEmpty() ? null : MedicalApi.get().plan(her, patient, s);
            if (use == null) continue;
            if (!brain.apply(her, patient)) return;
            using = s.copyWithCount(1);
            slot = i;
            on = patient;
            int ticks = Math.max(1, (int) Math.round(use.ticks() * (her.persona().specialty() == Specialty.MEDIC ? MEDIC_PACE : 1)));
            doneAt = now + ticks;
            her.act("act_med_" + use.motion(), ticks);
            if (patient != her) her.say(Lines.HEALING_OTHER);
            return;
        }
    }

    /** Done: what she used is used, if it is still where it was and still treats them; one of it gone. */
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
        carried.extractItem(at, 1, false);
        Carried.flush(her);
        if (Carried.count(her, kind) == 0) her.say(Lines.LOW_MEDS);
    }

    /** Stops what she was using, nothing spent. */
    void cancel() {
        reset(SquadBrains.of(her));
    }

    private void reset(@Nullable SquadBrain brain) {
        if (brain != null && on != null) brain.applied(her, on.getUUID());
        using = null;
        slot = -1;
        on = null;
        doneAt = -1;
    }

    /** Whom she is putting something on now, as her brain has it too; null for no one. For tests. */
    @Nullable LivingEntity treating() {
        SquadBrain brain = SquadBrains.of(her);
        return using == null || on == null || brain == null || !her.getUUID().equals(brain.applier(on.getUUID())) ? null : on;
    }
}
