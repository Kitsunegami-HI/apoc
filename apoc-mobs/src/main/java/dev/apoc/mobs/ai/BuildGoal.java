package dev.apoc.mobs.ai;

import dev.apoc.mobs.block.AshClot;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.threat.Ability;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

/**
 * Grows its own way to whom it cannot get at on foot, of {@link AshClot}s (design doc, mobs: building): a flight of steps up
 * to one above it, a pillar under itself once it stands too near for steps, and a bridge over a gap, over water and lava too.
 * The others come up by it as by any stairs. What stands in the way is {@link BreachGoal}'s. It builds from the same budget
 * as they break from ({@link Breaking}), and by the same rules.
 */
public class BuildGoal extends Goal {
    /** One clot in so many ticks, and how long it tries to get onto one before it gives up. */
    private static final int EVERY = 8, STUCK = 40;
    /** Higher than this it is not reached by a jump, in blocks. */
    private static final double ABOVE = 1.2;
    /** It begins its steps no further from under whom it is after than it has to rise, and this much. */
    private static final int ROOM = 4;

    private final Infected mob;
    private Direction way = Direction.NORTH;
    /** Where it is to stand next, and for how long it has been trying. */
    private @Nullable BlockPos next;
    private int wait, trying;
    /** Where it jumped from, to put a clot there while it is in the air. */
    private @Nullable BlockPos under;

    public BuildGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if ((mob.tickCount + mob.getId()) % 10 != 0 || !mob.onGround() || !able()) return false;
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive() || mob.canStrike(target) || Climbing.hasWay(mob)) return false;
        return step(target) != null;
    }

    private boolean able() {
        return mob.has(Ability.BUILD) && !mob.archetype().ofTheWater() && !mob.isLying() && !mob.isArmless() && mob.aboard() == null && !mob.scaling();
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = mob.getTarget();
        return trying < STUCK && able() && target != null && target.isAlive() && !mob.canStrike(target) && (next != null || under != null || !mob.onGround() || step(target) != null);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        next = under = null;
        wait = trying = 0;
        mob.getNavigation().stop();
    }

    @Override
    public void stop() {
        next = null;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        LivingEntity target = mob.getTarget();
        if (target == null || !(mob.level() instanceof ServerLevel level)) return;
        wait--;
        if (next != null) {
            trying++;
            Vec3 to = Vec3.atBottomCenterOf(next);
            mob.getLookControl().setLookAt(to.x, to.y + 1.6, to.z);
            double off = mob.position().subtract(to).horizontalDistanceSqr();
            // Onto the middle of it, slowly at the last: the next clot needs all the room beside it.
            mob.getMoveControl().setWantedPosition(to.x, to.y, to.z, off < 0.5 ? 0.55 : 1);
            if (next.getY() > mob.getY() + 0.5 && mob.onGround()) mob.getJumpControl().jump();
            if (!mob.onGround() || Math.abs(mob.getY() - next.getY()) > 0.1 || off > 0.03) return;
            next = null;
            trying = 0;
        }
        if (under != null) {
            trying++;
            if (mob.getY() > under.getY() + 1.02 && put(level, under)) {
                under = null;
                trying = 0;
            } else if (mob.onGround()) {
                under = mob.getY() > under.getY() + 0.5 ? null : under;
                if (under != null) mob.getJumpControl().jump();
            }
            return;
        }
        if (wait > 0 || !mob.onGround()) return;
        Step step = step(target);
        if (step == null) return;
        if (step.under()) {
            under = step.clot();
            mob.getJumpControl().jump();
            return;
        }
        if (free(step.clot()) && mob.getBoundingBox().intersects(new AABB(step.clot()))) {
            // It stands half where that is to go.
            next = BlockPos.containing(mob.getX(), mob.getY() + 0.2, mob.getZ());
            return;
        }
        if (solid(step.clot()) || put(level, step.clot())) {
            next = step.clot().above();
            wait = EVERY;
        } else trying++;
    }

    /** The next clot, and whether that goes under itself as it jumps. */
    private record Step(BlockPos clot, boolean under) {}

    private @Nullable Step step(LivingEntity target) {
        BlockPos here = BlockPos.containing(mob.getX(), mob.getY() + 0.2, mob.getZ());
        double dx = target.getX() - mob.getX(), dz = target.getZ() - mob.getZ(), off = Math.hypot(dx, dz), up = target.getY() - mob.getY();
        if (off > 0.7) way = Direction.getNearest(dx, 0, dz);
        BlockPos ahead = here.relative(way);
        if (up > ABOVE) {
            if (off > up + ROOM) return null;
            if (off >= up && free(ahead) && free(ahead.above()) && free(ahead.above(2)) && free(here.above(2))) return new Step(ahead, false);
            return free(here) && free(here.above(2)) ? new Step(here, true) : null;
        }
        // Level with them, or above: across whatever it would fall into.
        if (off < 1 || up < -2 || !free(ahead) || !free(ahead.above()) || solid(ahead.below())) return null;
        return new Step(ahead.below(), false);
    }

    private boolean free(BlockPos at) {
        BlockState state = mob.level().getBlockState(at);
        return state.getCollisionShape(mob.level(), at).isEmpty();
    }

    private boolean solid(BlockPos at) {
        return !free(at);
    }

    private boolean put(ServerLevel level, BlockPos at) {
        BlockState was = level.getBlockState(at);
        if (!was.canBeReplaced() || level.isOutsideBuildHeight(at) || !Breaking.mayChange(mob, level, at) || !Breaking.budgetAllows(level, at)
                || !level.getEntitiesOfClass(LivingEntity.class, new AABB(at), e -> e.isAlive() && !e.isSpectator()).isEmpty()) return false;
        BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, at);
        if (!level.setBlockAndUpdate(at, AshClot.BLOCK.get().defaultBlockState())) return false;
        if (EventHooks.onBlockPlace(mob, before, Direction.UP)) {
            before.restore(0);
            return false;
        }
        Breaking.charge(level, at);
        level.playSound(null, at, SoundEvents.GRAVEL_PLACE, mob.getSoundSource(), 1, 0.6F);
        mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        level.broadcastEntityEvent(mob, Infected.EVENT_ATTACK);
        return true;
    }
}
