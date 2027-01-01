package dev.apoc.mobs.ai;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.threat.Ability;
import dev.apoc.mobs.threat.Peril;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Breaks what stands between it and its target, or the generator it is going for ({@link GeneratorGoal}) (design doc,
 * mobs: breaching only with a target and a blocked path). With {@link Ability#BREAK_DOORS}, closed wooden doors and
 * {@code #apoc:doorlike}; with {@link Ability#BREACH}, anything in {@code #apoc:breakable}. It hits the block for a while (longer the harder it is), showing the cracks, then breaks it if {@link Breaking} still
 * allows and the budget has room; while the budget is spent it keeps hitting. Never without arms.
 */
public class BreachGoal extends Goal {
    /** Ticks of hitting per point of the block's hardness, on top of {@link #BASE_TICKS}. */
    static final int TICKS_PER_HARDNESS = 40;
    static final int BASE_TICKS = 40;

    private final Infected mob;
    private @Nullable BlockPos block;
    /** The generator it was going for as it started; null if it was after its target. */
    private @Nullable BlockPos generator;
    private BlockState state;
    private int hits, needed;
    /** The crack stage last sent to clients, so it is sent only when it changes (as vanilla's door breaking does). */
    private int stage;

    public BreachGoal(Infected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if ((mob.tickCount + mob.getId()) % 10 != 0 || !mob.canBreak()) return false;
        Vec3 to = destination();
        if (to == null) return false;
        Path path = mob.getNavigation().getPath();
        boolean blocked = mob.horizontalCollision || path == null || path.isDone() || !path.canReach();
        if (!blocked) return false;
        generator = mob.generator();
        block = blocker(to);
        if (block != null && mob.goesOffOnTouch()) {
            // It does not work at a door: it goes off against it.
            mob.light();
            block = null;
        }
        return block != null;
    }

    @Override
    public void start() {
        state = mob.level().getBlockState(block);
        hits = 0;
        stage = -1;
        needed = ticks(mob, block, state, mob.hasSmashingArm());
        mob.getNavigation().stop();
    }

    /** A smashing arm is twice as fast at what the others can break too. */
    /** Far out all of them are faster at it ({@link MobsConfig#digging}). */
    static int ticks(Mob mob, BlockPos block, BlockState state, boolean smashing) {
        float peril = mob instanceof Infected infected ? infected.peril() : mob.level() instanceof ServerLevel level ? Peril.at(level, block) : 0;
        return (int) Math.max(5, hits(mob, block, state, smashing) / MobsConfig.digging(peril));
    }

    private static int hits(Mob mob, BlockPos block, BlockState state, boolean smashing) {
        int most = BASE_TICKS + Math.round(TICKS_PER_HARDNESS * Math.max(0, state.getDestroySpeed(mob.level(), block)));
        return smashing && state.is(ApocTags.Blocks.BREAKABLE) ? most / 2 : most;
    }

    @Override
    public boolean canContinueToUse() {
        // Not for somewhere it is no longer going.
        return block != null && Objects.equals(generator, mob.generator()) && destination() != null && mob.canBreak()
                && mob.level().getBlockState(block) == state && block.closerToCenterThan(mob.position(), 2.5);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        // Broken: vanilla ticks a goal once more before it asks whether it goes on.
        if (block == null) return;
        mob.getLookControl().setLookAt(block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5);
        if (hits < needed) hits++;
        if (hits % 20 == 1) {
            mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            mob.level().broadcastEntityEvent(mob, Infected.EVENT_ATTACK);
            if (state.getBlock() instanceof DoorBlock) mob.level().levelEvent(1019, block, 0);
            else mob.playSound(state.getSoundType(mob.level(), block, mob).getHitSound(), 1.0F, 0.8F);
        }
        int now = Math.min(9, hits * 10 / needed);
        if (now != stage) {
            stage = now;
            mob.level().destroyBlockProgress(mob.getId(), block, now);
        }
        if (hits >= needed && (mob.tickCount % 10 == 0) && Breaking.tryBreak(mob, block)) {
            if (state.getBlock() instanceof DoorBlock) mob.level().levelEvent(1021, block, 0);
            block = null;
        }
    }

    /**
     * Where it is trying to get: the generator it is going for, else its target; null with neither, or once it can strike
     * it (the door is down, the player came round): then it stops hitting the block.
     */
    private @Nullable Vec3 destination() {
        BlockPos generator = mob.generator();
        if (generator != null) return mob.canStrike(generator) ? null : generator.getBottomCenter();
        LivingEntity target = mob.getTarget();
        return target != null && target.isAlive() && !mob.canStrike(target) ? target.position() : null;
    }

    @Override
    public void stop() {
        if (block != null) mob.level().destroyBlockProgress(mob.getId(), block, -1);
        block = null;
    }

    /**
     * The block in its way: at its feet or head, a step toward where it is going (the next node of its path, or
     * {@code to}). Doors need {@link Ability#BREAK_DOORS} and must be closed; anything else needs {@link Ability#BREACH}.
     */
    private @Nullable BlockPos blocker(Vec3 to) {
        double tx = to.x, tz = to.z;
        Path path = mob.getNavigation().getPath();
        BlockPos next = null;
        if (path != null && !path.isDone()) {
            Node node = path.getNextNode();
            next = node.asBlockPos();
            tx = node.x + 0.5;
            tz = node.z + 0.5;
        }
        Direction toward = Direction.getNearest(tx - mob.getX(), 0, tz - mob.getZ());
        BlockPos here = mob.blockPosition();
        BlockPos ahead = here.relative(toward);
        // Its own block too: pressed against a door, it stands in the door's block.
        List<BlockPos> candidates = new ArrayList<>(List.of(here, here.above(), ahead, ahead.above()));
        boolean digs = mob.has(Ability.DIG);
        // To one below it, straight down once it is over them, and down a step at a time before that.
        if (digs && to.y < mob.getY() - 1) candidates.add(Math.hypot(to.x - mob.getX(), to.z - mob.getZ()) < 2 ? here.below() : ahead.below());
        if (next != null) {
            candidates.add(next);
            candidates.add(next.above());
        }
        for (BlockPos pos : candidates) {
            BlockState s = mob.level().getBlockState(pos);
            if (s.isAir() || !(mob.level() instanceof ServerLevel)) continue;
            boolean door = s.is(BlockTags.WOODEN_DOORS) || s.is(ApocTags.Blocks.DOORLIKE);
            if (door && (!mob.has(Ability.BREAK_DOORS) || s.getOptionalValue(DoorBlock.OPEN).orElse(false))) continue;
            if (!door && !digs && !mob.has(Ability.BREACH) && !mob.hasSmashingArm()) continue;
            if (Breaking.allowed(mob, pos, s)) return pos;
        }
        return null;
    }
}
