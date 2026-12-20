package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.CeilingRails;
import dev.apoc.mobs.npc.Awareness;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Owns all movement for rail-bound bosses ({@link BanditTier#rail}): permanently claims {@link Flag#MOVE} at priority 1
 * so ground navigation goals never walk the boss off its ceiling rail. Slides strictly center-to-center beneath connected
 * powered ceiling rails when energized, and completely immobilizes the boss when unpowered or severed from the track.
 */
public final class RailMoveGoal extends Goal {
    private static final int MAX_NODES = 512;
    private static final int REPLAN_EVERY = 10;
    private static final int CLANK_EVERY = 16;

    private final Bandit bandit;
    private final List<BlockPos> path = new ArrayList<>();
    private int replanIn;
    private int patrolPause;
    private int clankIn;
    private boolean wasEngaged;

    public RailMoveGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        return bandit.tier().rail().isPresent();
    }

    @Override
    public boolean canContinueToUse() {
        return bandit.tier().rail().isPresent();
    }

    @Override
    public void stop() {
        path.clear();
        replanIn = 0;
        wasEngaged = false;
        bandit.getNavigation().stop();
    }

    @Override
    public void tick() {
        bandit.getNavigation().stop();
        bandit.setZza(0);
        bandit.setXxa(0);

        BanditTier.Rail rail = bandit.tier().rail().orElse(null);
        if (rail == null) return;

        CeilingRails.Node current = bandit.currentRailNode();
        if (current == null || !current.powered()) {
            path.clear();
            replanIn = 0;
            Vec3 v = bandit.getDeltaMovement();
            bandit.setDeltaMovement(0, v.y, 0);
            return;
        }

        LivingEntity target = bandit.getTarget();
        Awareness.Sighting seen = target == null ? null : bandit.awareness().of(target);
        Awareness.Clue clue = target == null ? bandit.awareness().clue() : null;
        boolean engaged = seen != null || clue != null;

        // At once when a fight starts, else every REPLAN_EVERY ticks: once in position the best node is where it already
        // stands, so the path stays empty and replanning on that would explore the whole track every tick.
        if (--replanIn <= 0 || (engaged && !wasEngaged)) {
            replan(current, target, seen, clue);
        }
        wasEngaged = engaged;
        // The rail ahead was broken or lost its power since the path was planned: it goes no further on it.
        if (!path.isEmpty()) {
            CeilingRails.Node ahead = CeilingRails.findOverhead(bandit.level(), path.getFirst());
            if (ahead == null || !ahead.powered()) {
                path.clear();
                replanIn = 0;
            }
        }

        if (path.isEmpty()) {
            // Settle cleanly onto the center of the current rail cell when stationary.
            Vec3 center = Vec3.atBottomCenterOf(current.feet());
            double dx = center.x - bandit.getX();
            double dz = center.z - bandit.getZ();
            double dist = Math.hypot(dx, dz);
            Vec3 v = bandit.getDeltaMovement();
            if (dist > 0.04) {
                double step = Math.min(rail.patrolSpeed(), dist);
                bandit.setDeltaMovement((dx / dist) * step, v.y, (dz / dist) * step);
            } else {
                bandit.setDeltaMovement(0, v.y, 0);
            }
            return;
        }

        BlockPos nextFeet = path.getFirst();
        Vec3 wp = Vec3.atBottomCenterOf(nextFeet);
        double dx = wp.x - bandit.getX();
        double dz = wp.z - bandit.getZ();
        double horizDist = Math.hypot(dx, dz);
        if (horizDist <= 0.12) {
            path.removeFirst();
            if (path.isEmpty()) {
                Vec3 v = bandit.getDeltaMovement();
                bandit.setDeltaMovement(0, v.y, 0);
                if (!engaged) patrolPause = 30 + bandit.getRandom().nextInt(31);
                return;
            }
            nextFeet = path.getFirst();
            wp = Vec3.atBottomCenterOf(nextFeet);
            dx = wp.x - bandit.getX();
            dz = wp.z - bandit.getZ();
            horizDist = Math.hypot(dx, dz);
        }

        double speed = engaged ? rail.slideSpeed() : rail.patrolSpeed();
        double step = Math.min(speed, horizDist);
        Vec3 v = bandit.getDeltaMovement();
        if (horizDist > 1e-4) {
            bandit.setDeltaMovement((dx / horizDist) * step, v.y, (dz / horizDist) * step);
            if (target == null && bandit.awareness().suspected(0.5F) == null) {
                bandit.getLookControl().setLookAt(wp.x, wp.y + bandit.getEyeHeight(), wp.z, 20, 20);
                float travelYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
                float nextYaw = Mth.approachDegrees(bandit.getYRot(), travelYaw, 15F);
                bandit.setYRot(nextYaw);
                bandit.setYBodyRot(nextYaw);
            }
        }
        if (step > 0.02 && --clankIn <= 0) {
            clankIn = CLANK_EVERY;
            bandit.playSound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.35F, 0.55F + bandit.getRandom().nextFloat() * 0.1F);
        }
    }

    private void replan(CeilingRails.Node current, LivingEntity target, Awareness.Sighting seen, Awareness.Clue clue) {
        replanIn = REPLAN_EVERY;
        boolean patrol = seen == null && clue == null;
        // On patrol it keeps on to where it is going, or waits out its pause, before it looks over the track again.
        if (patrol) {
            if (!path.isEmpty()) return;
            if (patrolPause > 0) {
                patrolPause -= REPLAN_EVERY;
                return;
            }
        }
        CeilingRails.Graph graph = CeilingRails.explore(bandit.level(), current, bandit::isWithinRestriction, MAX_NODES);
        if (graph.nodes().size() <= 1) {
            path.clear();
            return;
        }

        BlockPos goal;
        if (target != null && seen != null) {
            goal = pickCombatNode(graph, target, seen.at());
        } else if (clue != null) {
            goal = pickClosestNode(graph, clue.at());
        } else {
            goal = pickPatrolNode(graph, current);
        }

        path.clear();
        if (goal != null && !goal.equals(current.feet())) {
            path.addAll(graph.pathTo(goal));
        }
    }

    private BlockPos pickCombatNode(CeilingRails.Graph graph, LivingEntity target, Vec3 foeAt) {
        Vec3 foeEye = new Vec3(foeAt.x, foeAt.y + target.getEyeHeight(), foeAt.z);
        BlockPos bestLos = null;
        double bestLosScore = Double.NEGATIVE_INFINITY;
        BlockPos bestClose = null;
        double bestCloseDistSq = Double.POSITIVE_INFINITY;
        int bestCloseSteps = Integer.MAX_VALUE;

        for (CeilingRails.Node node : graph.nodes()) {
            Vec3 pos = Vec3.atBottomCenterOf(node.feet());
            double distSq = pos.distanceToSqr(foeAt);
            int steps = graph.stepsTo(node.feet());
            if (distSq < bestCloseDistSq - 0.25 || (Math.abs(distSq - bestCloseDistSq) <= 0.25 && steps < bestCloseSteps)) {
                bestCloseDistSq = distSq;
                bestCloseSteps = steps;
                bestClose = node.feet();
            }

            if (distSq > 30 * 30) continue;
            Vec3 eye = pos.add(0, bandit.getEyeHeight(), 0);
            if (!clearSight(eye, foeEye)) continue;
            double dist = Math.sqrt(distSq);
            double score = 100.0 - Math.abs(dist - 9.5) * 1.4 - steps * 0.3;
            if (dist < 4.0) score -= (4.0 - dist) * 3.0;
            if (dist > 18.0) score -= (dist - 18.0) * 1.2;
            if (score > bestLosScore) {
                bestLosScore = score;
                bestLos = node.feet();
            }
        }
        return bestLos != null ? bestLos : bestClose;
    }

    private BlockPos pickClosestNode(CeilingRails.Graph graph, Vec3 to) {
        BlockPos best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        int bestSteps = Integer.MAX_VALUE;
        for (CeilingRails.Node node : graph.nodes()) {
            double distSq = Vec3.atBottomCenterOf(node.feet()).distanceToSqr(to);
            int steps = graph.stepsTo(node.feet());
            if (distSq < bestDistSq - 0.25 || (Math.abs(distSq - bestDistSq) <= 0.25 && steps < bestSteps)) {
                bestDistSq = distSq;
                bestSteps = steps;
                best = node.feet();
            }
        }
        return best;
    }

    private BlockPos pickPatrolNode(CeilingRails.Graph graph, CeilingRails.Node current) {
        List<BlockPos> far = new ArrayList<>();
        List<BlockPos> other = new ArrayList<>();
        Vec3 here = Vec3.atBottomCenterOf(current.feet());
        for (CeilingRails.Node node : graph.nodes()) {
            if (node.feet().equals(current.feet())) continue;
            other.add(node.feet());
            if (Vec3.atBottomCenterOf(node.feet()).distanceToSqr(here) >= 25.0) {
                far.add(node.feet());
            }
        }
        List<BlockPos> pool = far.isEmpty() ? other : far;
        return pool.isEmpty() ? null : pool.get(bandit.getRandom().nextInt(pool.size()));
    }

    private boolean clearSight(Vec3 eye, Vec3 targetEye) {
        return bandit.level().clip(new ClipContext(eye, targetEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bandit))
                .getType() == HitResult.Type.MISS;
    }
}
