package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Duty;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Following a player indoors (the squad AI plan, 七: 平时在屋里走), on top of the formation's indoor shape:
 * <ul>
 *   <li><b>Into the next room</b>: he goes through a doorway; his companions follow him through one by one, the one
 *   watching the rear last, facing back the way they came while she waits. The first through slices the pie on her way
 *   ({@link Job.Kind#PIE}): from a few steps back she shows herself to the room past the doorway a little at a time.</li>
 *   <li><b>Along a corridor</b> (indoors, narrow across his way): they bound, one covering while the other moves up, then
 *   the other.</li>
 * </ul>
 */
final class Indoors {
    /** How long after he went through a doorway they are still following him through it (ticks). */
    static final int THROUGH_MOST = 400;
    /** How far past a doorway one is through it (blocks along his way). */
    static final double PAST = 0.6;
    /** How long a bound lasts at most before the halves swap, and at least (ticks); within this of her place, a mover is up (blocks). */
    static final int BOUND_MOST = 40, BOUND_LEAST = 20;
    static final double UP = 1.5;

    /** He went through a doorway: where, which way, when; who follows him through it in what order, and who slices. */
    static final class Through {
        final BlockPos door;
        final Vec3 way;
        final long at;
        final List<UUID> queue = new ArrayList<>();
        final Map<UUID, Vec3> waitAt = new HashMap<>();
        @Nullable UUID slicer;
        boolean sliced;

        Through(BlockPos door, Vec3 way, long at) {
            this.door = door.immutable();
            this.way = way;
            this.at = at;
        }

        Vec3 middle() {
            return Vec3.atBottomCenterOf(door);
        }

        /** How far {@code at} is past the doorway, along his way (negative: not through). */
        double past(Vec3 at) {
            Vec3 d = at.subtract(middle());
            return d.x * way.x + d.z * way.z;
        }
    }

    /** A corridor's bounds: which half moves, since when, where the others hold. */
    static final class Bounds {
        int phase;
        long phaseAt;
        final Map<UUID, Vec3> holdAt = new HashMap<>();
    }

    final Map<UUID, Through> through = new HashMap<>();
    final Map<UUID, Bounds> bounds = new HashMap<>();
    /** Where each player last stood in a doorway, so a new one is seen once. */
    private final Map<UUID, BlockPos> inDoorway = new HashMap<>();

    /** Reads each player as he is now: through a doorway, or along a corridor. */
    void round(SquadBrain brain, long now) {
        for (ServerPlayer p : brain.players) {
            UUID pid = p.getUUID();
            BlockPos feet = p.blockPosition();
            Leader l = brain.leaderOf(pid);
            if (Terrain.doorway(brain.level, feet) && l != null) {
                if (!feet.equals(inDoorway.get(pid))) {
                    inDoorway.put(pid, feet.immutable());
                    Through t = new Through(feet, l.travel(), now);
                    // Who follows him through, in order: the nearest the doorway first, the one on the rear last.
                    List<CompanionEntity> his = new ArrayList<>();
                    for (CompanionEntity c : brain.members) {
                        SquadBrain.Assignment a = brain.assigned.get(c.getUUID());
                        if (!pid.equals(c.getOwnerUUID()) || !Duty.canAct(c) || a == null || a.job.kind() != Job.Kind.FORMATION) continue;
                        if (t.past(c.position()) < 0) his.add(c);
                    }
                    his.sort(Comparator.comparingInt((CompanionEntity c) -> rear(brain, c) ? 1 : 0)
                            .thenComparingDouble(c -> c.position().distanceToSqr(t.middle())));
                    for (CompanionEntity c : his) t.queue.add(c.getUUID());
                    if (!t.queue.isEmpty()) through.put(pid, t);
                }
            } else {
                inDoorway.remove(pid);
            }
            Through t = through.get(pid);
            if (t != null && (now - t.at > THROUGH_MOST || t.queue.stream().allMatch(id -> passed(brain, t, id)))) through.remove(pid);
            Bounds b = bounds.get(pid);
            // A corridor: indoors (under a roof), and narrow across the way he goes. (A narrow way in the open is a file.)
            boolean corridor = l != null && l.ground == Formation.Ground.INDOOR && narrow(brain, p, l, now) && !brain.fighting();
            if (!corridor) bounds.remove(pid);
            else if (b == null) {
                b = new Bounds();
                b.phaseAt = now;
                bounds.put(pid, b);
            }
        }
        through.keySet().removeIf(id -> brain.players.stream().noneMatch(p -> p.getUUID().equals(id)));
        bounds.keySet().removeIf(id -> brain.players.stream().noneMatch(p -> p.getUUID().equals(id)));
    }

    /** Whether each player's way is narrow across, as last read, and when. */
    private final Map<UUID, Boolean> narrow = new HashMap<>();
    private final Map<UUID, Long> narrowAt = new HashMap<>();

    /** Whether the way {@code p} goes is narrow across where he is (as a narrow way is for the formation); read now and then. */
    private boolean narrow(SquadBrain brain, ServerPlayer p, Leader l, long now) {
        Long at = narrowAt.get(p.getUUID());
        if (at == null || now - at >= 20) {
            Vec3 right = Formation.right(l.travel()), from = p.position().add(0, 0.6, 0);
            double across = Terrain.clear(brain.level, from, right, 6) + Terrain.clear(brain.level, from, right.scale(-1), 6);
            narrow.put(p.getUUID(), across <= Terrain.NARROW);
            narrowAt.put(p.getUUID(), now);
        }
        return narrow.getOrDefault(p.getUUID(), false);
    }

    private static boolean rear(SquadBrain brain, CompanionEntity c) {
        SquadBrain.Assignment a = brain.assigned.get(c.getUUID());
        return a != null && a.job.slot() == SlotKind.REAR_GUARD;
    }

    private static boolean passed(SquadBrain brain, Through t, UUID id) {
        for (CompanionEntity c : brain.members) if (c.getUUID().equals(id)) return t.past(c.position()) > PAST || !Duty.canAct(c);
        return true;
    }

    /**
     * {@code c}'s place in her player's formation, as indoors has it: through a doorway after him one at a time (waiting
     * her turn out of the way, the rear watcher facing back; the first slicing the pie), or along a corridor by bounds.
     */
    Job adjust(SquadBrain brain, CompanionEntity c, Job job, List<CompanionEntity> his, long now) {
        if (job.kind() != Job.Kind.FORMATION || job.leader() == null) return job;
        Through t = through.get(job.leader());
        if (t != null && t.queue.contains(c.getUUID()) && t.past(c.position()) <= PAST) {
            UUID head = null;
            for (UUID id : t.queue) {
                if (!passed(brain, t, id)) {
                    head = id;
                    break;
                }
            }
            if (c.getUUID().equals(head)) {
                t.waitAt.remove(c.getUUID());
                if (!t.sliced && (t.slicer == null || t.slicer.equals(c.getUUID()))) {
                    t.slicer = c.getUUID();
                    return new Job(Job.Kind.PIE, "pie|" + t.door.asLong() + "|" + c.getUUID(), job.leader(), t.middle(), Formation.yaw(t.way), null, job.slot(), false,
                            Halt.MOVING, true);
                }
                return job;
            }
            if (t.slicer != null && t.slicer.equals(head) && !c.getUUID().equals(head)) {
                // The one slicing is through: the pie is done with.
                t.sliced = t.sliced || passed(brain, t, t.slicer);
            }
            Vec3 wait = t.waitAt.computeIfAbsent(c.getUUID(), id -> waitSpot(brain, t, c));
            boolean last = t.queue.getLast().equals(c.getUUID());
            float yaw = last ? Formation.yaw(t.way.scale(-1)) : SquadBrain.yawOf(wait, t.middle());
            return holding(job, wait, yaw);
        }
        if (t != null && t.slicer != null && t.slicer.equals(c.getUUID()) && t.past(c.position()) > PAST) t.sliced = true;
        Bounds b = bounds.get(job.leader());
        if (b != null && his.size() >= 2 && job.halt() == Halt.MOVING) return bound(b, c, job, his, now);
        return job;
    }

    /** Where one waits her turn at a doorway: where she is, unless she is in the doorway's way; then two back from it. */
    private static Vec3 waitSpot(SquadBrain brain, Through t, CompanionEntity c) {
        BlockPos at = c.blockPosition();
        if (Terrain.doorway(brain.level, at) || Terrain.beforeDoorway(brain.level, at)) {
            Vec3 back = t.middle().subtract(t.way.scale(2.5));
            Vec3 side = Formation.right(t.way).scale(Math.signum(Formation.right(t.way).dot(c.position().subtract(t.middle()))) >= 0 ? 1.5 : -1.5);
            return back.add(side);
        }
        return c.position();
    }

    /**
     * A corridor: the halves of his following companions (by their places, front to back, every other one) take turns:
     * one half moves up to its places while the other holds where it was, watching ahead; once the movers are up (or the
     * bound has gone on long enough), the halves swap.
     */
    private Job bound(Bounds b, CompanionEntity c, Job job, List<CompanionEntity> his, long now) {
        List<CompanionEntity> order = new ArrayList<>(his);
        order.sort(Comparator.comparing(CompanionEntity::getUUID));
        int i = order.indexOf(c);
        if (i < 0) return job;
        boolean moves = i % 2 == b.phase % 2;
        if (moves) {
            b.holdAt.remove(c.getUUID());
            boolean up = Math.hypot(c.getX() - job.anchor().x, c.getZ() - job.anchor().z) <= UP;
            if ((up || now - b.phaseAt >= BOUND_MOST) && now - b.phaseAt >= BOUND_LEAST && i == firstMover(order, b)) {
                b.phase++;
                b.phaseAt = now;
            }
            return job;
        }
        Vec3 hold = b.holdAt.computeIfAbsent(c.getUUID(), id -> c.position());
        return holding(job, hold, job.yaw());
    }

    /**
     * Her place held where she is told, watching {@code yaw}: a hold, not a place in the moving formation (which goes on
     * with him); under the formation place's key, so that she keeps that place.
     */
    private static Job holding(Job job, Vec3 at, float yaw) {
        return new Job(Job.Kind.HOLD, job.key(), job.leader(), at, yaw, null, job.slot(), false, Halt.MOVING, false);
    }

    private static int firstMover(List<CompanionEntity> order, Bounds b) {
        for (int i = 0; i < order.size(); i++) if (i % 2 == b.phase % 2) return i;
        return 0;
    }

    /** For tests: whether {@code leader}'s companions are bounding now. */
    boolean bounding(UUID leader) {
        return bounds.containsKey(leader);
    }

    static float wrap(float yaw) {
        return Mth.wrapDegrees(yaw);
    }
}
