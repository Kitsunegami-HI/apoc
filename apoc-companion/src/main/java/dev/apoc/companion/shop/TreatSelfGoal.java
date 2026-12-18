package dev.apoc.companion.shop;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.lib.service.MedicalApi;
import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 千两 keeping shop treats herself from her supplies when nothing threatens: whichever of them apoc-medical says has
 * something to treat now ({@code MedicalApi#plan}), taking as long as its use takes, its motion on her (the spec's
 * {@code act_med_*}), then used ({@code MedicalApi#use}) if she was let finish. A pause between.
 *
 * <p>A companion in her squad's brain is seen to as its brain has it (design doc: companions, squad AI, 实际做法：救治;
 * {@code body.Care}). Out of it (off duty, her owner away) she treats herself the same way as here, but only from what
 * she carries (her rig and backpack; 只用她身上带的); when she has used up the last of a thing, she says so.
 */
public final class TreatSelfGoal extends Goal {
    static final int BETWEEN = 40;

    private final CompanionEntity her;
    /** What she planned to use, and where it lies: in what she carries (its slot), or -1 for her shop's supplies. */
    private @Nullable ItemStack planned, using;
    private int plannedSlot, usingSlot;
    private @Nullable MedicalApi.Use plan;
    private long done, next;

    public TreatSelfGoal(CompanionEntity her) {
        this.her = her;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!dev.apoc.companion.hub.Duty.canAct(her) || !her.calm() || her.level().getGameTime() < next) return false;
        if (her.keepsShop()) {
            List<ItemStack> supplies = her.supplies();
            for (ItemStack s : supplies) if (planned(s, -1)) return true;
        } else if (her.getOwnerUUID() != null && SquadBrains.of(her) == null) {
            IItemHandler carried = Carried.of(her);
            for (int i = 0; i < carried.getSlots(); i++) if (planned(carried.getStackInSlot(i), i)) return true;
        }
        return false;
    }

    /** Whether {@code s} would treat her now: then it is what she plans to use. */
    private boolean planned(ItemStack s, int slot) {
        MedicalApi.Use use = s.isEmpty() ? null : MedicalApi.get().plan(her, s);
        if (use == null) return false;
        planned = s;
        plannedSlot = slot;
        plan = use;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return using != null && her.calm() && dev.apoc.companion.hub.Duty.canAct(her) && her.level().getGameTime() < done
                && (usingSlot < 0 || SquadBrains.of(her) == null);
    }

    @Override
    public void start() {
        her.getNavigation().stop();
        using = planned;
        usingSlot = plannedSlot;
        done = her.level().getGameTime() + plan.ticks();
        her.act("act_med_" + plan.motion(), plan.ticks());
    }

    @Override
    public void stop() {
        if (using != null && her.level().getGameTime() >= done) {
            if (usingSlot < 0) {
                if (MedicalApi.get().use(her, using)) using.shrink(1);
            } else {
                fromCarried();
            }
        }
        her.supplies().removeIf(ItemStack::isEmpty);
        using = null;
        next = her.level().getGameTime() + BETWEEN;
    }

    /** Uses what she planned to from what she carries, if it is still where it was; says her medicine runs low if it was the last of its kind. */
    private void fromCarried() {
        IItemHandler carried = Carried.of(her);
        if (usingSlot >= carried.getSlots()) return;
        ItemStack there = carried.getStackInSlot(usingSlot);
        if (!ItemStack.isSameItemSameComponents(there, using) || !MedicalApi.get().use(her, there)) return;
        ItemStack kind = there.copyWithCount(1);
        carried.extractItem(usingSlot, 1, false);
        if (Carried.count(her, kind) == 0) her.say(dev.apoc.companion.Lines.LOW_MEDS);
    }
}
