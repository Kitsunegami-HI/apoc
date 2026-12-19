package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Duty;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * A companion at a fighting job of her squad brain's (a position in a fight, a bound of a retreat under fire, dragging one
 * down): her fighting body ({@link Fight}) sees to all of it, moving, standing, shooting, reloading and throwing. Before
 * her plain shooting and her job, after her reflexes. Not keeping shop, able to act.
 */
public final class FightGoal extends Goal {
    private final CompanionEntity her;

    public FightGoal(CompanionEntity her) {
        this.her = her;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (her.getOwnerUUID() == null || her.keepsShop() || !Duty.canAct(her) || her.level().isClientSide()) return false;
        return her.body().job().kind().fighting();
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
        her.body().fight().start();
    }

    @Override
    public void stop() {
        her.body().fight().stop();
    }

    @Override
    public void tick() {
        her.body().fight().tick();
    }
}
