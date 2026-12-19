package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.ArmourRepair;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.lib.service.GunWear;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * A companion mending a worn piece of her own armour where she is, as her squad's brain has her ({@link Job.Kind#REPAIR};
 * design doc: companions, squad AI, 修护甲), as she treats herself ({@link Care}): she stops, crouches, her gun down,
 * facing the way she watched, and works at it with her hands ({@link ArmourRepair#CLIP}) for as long as a player's use of
 * what she mends it with takes (or {@link ArmourRepair#TICKS} for one that takes a player none); then it is used as a
 * player's use uses it (lib 1.33.0 {@code GunWear#repairWith}: one of it, or a kit's charges) and what she carries is
 * written back ({@link Carried#flush}). The worst piece first ({@link ArmourRepair#next}), one at a time. Cut short (her
 * job taken from her by an order, an enemy known to the squad), nothing is spent. When she has nothing left that mends
 * armour, she says so ({@link Lines#OUT_OF_REPAIRS}).
 */
final class Mending {
    /** Between one repair and the next (ticks). */
    static final int BETWEEN = 10;

    private final CompanionEntity her;
    private @Nullable String jobKey;
    /** The piece she is mending, in which slot, with what kind of thing, until when; none: null. */
    private @Nullable EquipmentSlot slot;
    private @Nullable ItemStack piece, kind;
    private long doneAt = -1, nextAt;

    Mending(CompanionEntity her) {
        this.her = her;
    }

    void tick(Job j, long now) {
        if (!j.key().equals(jobKey)) {
            cancel();
            jobKey = j.key();
        }
        SquadBrain brain = SquadBrains.of(her);
        her.getNavigation().stop();
        // An enemy known: she stops at once, nothing spent (her brain gives her a fight next).
        if (brain == null || brain.fighting()) {
            cancel();
            return;
        }
        her.setGun(Doing.Gun.LOWERED);
        her.setStance(Doing.Stance.CROUCH);
        float yaw = Mth.approachDegrees(her.getYRot(), j.yaw(), 12);
        her.setYRot(yaw);
        her.yBodyRot = yaw;
        if (slot == null) {
            if (now >= nextAt) begin(now);
            return;
        }
        if (now >= doneAt) finish(now);
    }

    /** Begins on the worst of her low pieces with the first thing she has that mends it whole. */
    private void begin(long now) {
        ArmourRepair.Plan p = ArmourRepair.next(her);
        if (p == null) return;
        slot = p.slot();
        piece = p.piece();
        kind = p.with().copyWithCount(1);
        doneAt = now + p.ticks();
        her.act(ArmourRepair.CLIP, p.ticks());
    }

    /** Done: the piece mended, if it is still the one she began on and she still has that kind of thing for it. */
    private void finish(long now) {
        EquipmentSlot at = slot;
        ItemStack was = piece, with = kind;
        cancel();
        nextAt = now + BETWEEN;
        if (at == null || was == null || with == null) return;
        ArmourRepair.Plan p = ArmourRepair.of(her, at);
        if (p == null || p.piece() != was || !ItemStack.isSameItem(p.with(), with)) return;
        if (GunWear.get().repairWith(her, p.with(), was) <= 0) return;
        Carried.flush(her);
        if (!ArmourRepair.any(her, was)) her.say(Lines.OUT_OF_REPAIRS);
    }

    /** Stops what she was mending, nothing spent. */
    void cancel() {
        slot = null;
        piece = null;
        kind = null;
        doneAt = -1;
    }

    /** The slot of the piece she is mending now; null for none. For tests. */
    @Nullable EquipmentSlot mending() {
        return slot;
    }
}
