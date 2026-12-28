package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Whom one of the water is after: whoever it feels ({@link WaterInfected#feels}), and nobody else. It keeps to them as long as
 * it does; when it has not for a while they are gone, and if that was in the water it looks where they were.
 */
public class TouchGoal extends Goal {
    /** How long it stays after somebody it does not feel any more, in ticks, and how far from them at most, in blocks. */
    private static final int LOST = 40;
    private static final double FAR = 4;

    private final WaterInfected mob;
    private @Nullable LivingEntity felt;
    private int unfelt;

    public TouchGoal(WaterInfected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if ((mob.tickCount + mob.getId()) % 4 != 0) return false;
        // Somebody it was told of is somebody it has to feel, too.
        felt = mob.getTarget() != null ? mob.getTarget() : mob.prey();
        return felt != null;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = mob.getTarget();
        return target != null && Targets.fair(mob, target) && unfelt < LOST && mob.getBoundingBox().inflate(FAR).intersects(target.getBoundingBox());
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        mob.setTarget(felt);
        unfelt = 0;
    }

    @Override
    public void tick() {
        LivingEntity target = mob.getTarget();
        if (target == null) return;
        if (mob.holds() == null && !mob.feels(target) && !mob.canStrike(target)) {
            unfelt++;
            return;
        }
        unfelt = 0;
        mob.stir();
    }

    @Override
    public void stop() {
        LivingEntity target = mob.getTarget();
        mob.setTarget(null);
        if (target != null && target.isAlive() && target.isInWater() && Targets.fair(mob, target)) mob.follow(target.position());
    }
}
