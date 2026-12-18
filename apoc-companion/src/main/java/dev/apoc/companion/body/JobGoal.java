package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.hub.Duty;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * A companion at the job her squad's brain gave her ({@link Body}). Two of these: an urgent one before her shooting (an
 * order to be somewhere, someone to help up, far behind, in an aiming player's way) and the plain one after it, so that
 * she stands to shoot unless she must go. Not keeping shop, able to act (not down, not out cold), and not merely staying
 * where she is (off duty, her owner away: then she looks about as she stands).
 */
public final class JobGoal extends Goal {
    private final CompanionEntity her;
    private final boolean urgent;

    public JobGoal(CompanionEntity her, boolean urgent) {
        this.her = her;
        this.urgent = urgent;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (her.getOwnerUUID() == null || her.keepsShop() || !Duty.canAct(her) || her.level().isClientSide()) return false;
        Job.Kind kind = her.body().job().kind();
        if (kind == Job.Kind.STAY || kind.fighting()) return false;
        return !urgent || her.body().urgent();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        her.body().start();
    }

    @Override
    public void stop() {
        her.body().stop();
    }

    @Override
    public void tick() {
        her.body().tick();
    }
}
