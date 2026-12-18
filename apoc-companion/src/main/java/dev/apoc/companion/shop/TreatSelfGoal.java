package dev.apoc.companion.shop;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.lib.service.MedicalApi;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;

/**
 * 千两 keeping shop treats herself from her supplies when nothing threatens: whichever of them apoc-medical says has
 * something to treat now ({@code MedicalApi#plan}), taking as long as its use takes, its motion on her (the spec's
 * {@code act_med_*}), then used ({@code MedicalApi#use}) if she was let finish. A pause between.
 */
public final class TreatSelfGoal extends Goal {
    static final int BETWEEN = 40;

    private final CompanionEntity her;
    private @Nullable ItemStack planned, using;
    private @Nullable MedicalApi.Use plan;
    private long done, next;

    public TreatSelfGoal(CompanionEntity her) {
        this.her = her;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!her.keepsShop() || her.downed() || !her.calm() || her.level().getGameTime() < next) return false;
        for (ItemStack s : her.supplies()) {
            MedicalApi.Use use = s.isEmpty() ? null : MedicalApi.get().plan(her, s);
            if (use == null) continue;
            planned = s;
            plan = use;
            return true;
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        return using != null && her.calm() && !her.downed() && her.level().getGameTime() < done;
    }

    @Override
    public void start() {
        her.getNavigation().stop();
        using = planned;
        done = her.level().getGameTime() + plan.ticks();
        her.act("act_med_" + plan.motion(), plan.ticks());
    }

    @Override
    public void stop() {
        if (using != null && her.level().getGameTime() >= done && MedicalApi.get().use(her, using)) using.shrink(1);
        her.supplies().removeIf(ItemStack::isEmpty);
        using = null;
        next = her.level().getGameTime() + BETWEEN;
    }
}
