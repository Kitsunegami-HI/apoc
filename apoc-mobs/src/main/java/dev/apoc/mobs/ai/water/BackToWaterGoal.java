package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * On land with nobody to go for, and nothing heard for a while: back into the water, where it came out of it. One that never
 * was in any looks for some, as the game's drowned do.
 */
public class BackToWaterGoal extends Goal {
    /** How long it walks before it thinks again, in ticks; in how many places it looks for water, and how far off, in blocks. */
    private static final int LONGEST = 600, LOOKS = 10, ACROSS = 10;

    private final WaterInfected mob;
    private final double speed;
    private @Nullable BlockPos water;
    /** Whether the way back came to nothing: then it looks for water anew. */
    private boolean lost;
    private int ticks;

    public BackToWaterGoal(WaterInfected mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean idle() {
        return !mob.afloat() && mob.aboard() == null && mob.getTarget() == null && mob.lead() == null && mob.quiet();
    }

    @Override
    public boolean canUse() {
        if ((mob.tickCount + mob.getId()) % 20 != 0 || !idle()) return false;
        water = !lost && mob.shore() != null && wet(mob.shore()) ? mob.shore() : look();
        // In a stream too shallow to sink in, with nothing deeper about, it stands where it is.
        if (water == null && mob.isInWater()) mob.fallDormant();
        return water != null;
    }

    private boolean wet(BlockPos at) {
        return mob.level().getFluidState(at).is(FluidTags.WATER);
    }

    private @Nullable BlockPos look() {
        BlockPos here = mob.blockPosition();
        for (int i = 0; i < LOOKS; i++) {
            BlockPos at = here.offset(mob.getRandom().nextInt(2 * ACROSS + 1) - ACROSS, 2 - mob.getRandom().nextInt(8), mob.getRandom().nextInt(2 * ACROSS + 1) - ACROSS);
            if (wet(at) && wet(at.below())) return at;
        }
        return null;
    }

    @Override
    public boolean canContinueToUse() {
        return water != null && idle() && ticks < LONGEST;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        mob.getNavigation().moveTo(water.getX() + 0.5, water.getY(), water.getZ() + 0.5, speed);
    }

    @Override
    public void tick() {
        ticks++;
        // Paths end on the brink: the last step is over it.
        if (water != null && mob.getNavigation().isDone()) mob.getMoveControl().setWantedPosition(water.getX() + 0.5, water.getY(), water.getZ() + 0.5, speed);
    }

    @Override
    public void stop() {
        lost = ticks >= LONGEST;
        mob.getNavigation().stop();
    }
}
