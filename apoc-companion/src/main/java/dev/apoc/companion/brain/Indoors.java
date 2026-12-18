package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Duty;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Following a player indoors (the squad AI plan, 七: 平时在屋里走), on top of the formation's indoor shape:
 * <ul>
 *   <li><b>Into the next room</b>: he goes through a doorway under a roof (from one side of it to the other: a peek in
 *   and back is no going through); those of his companions whose places are now past it follow him through one by one,
 *   the one watching the rear last, facing back the way they came while she waits. The first through slices the pie on
 *   her way ({@link Job.Kind#PIE}): from a few steps back she shows herself to the room past the doorway a little at a
 *   time, then goes on to her place. He comes back out: they follow him as before.</li>
 *   <li><b>Along a corridor</b> (indoors, narrow across his way): they bound, one covering while the other moves up, then
 *   the other; not while they are going through a doorway.</li>
 * </ul>
 */
public final class Indoors {
    /** How long after he went through a doorway they are still following him through it (ticks). */
    static final int THROUGH_MOST = 400;
    /** How far past a doorway one is through it, and how far before it one is back out (blocks along the way through). */
    static final double PAST = 0.6, OUT = 0.5;
    /** All through and he gone this far from the doorway, they are done with it (blocks). */
    static final double GONE = 8;
    /**
     * Further than this between two rounds, he did not walk there (blocks): sprint-jumping he goes 1.8, on a horse at its
     * fastest under 4.
     */
    static final double JUMP = 6;
    /** How long a bound lasts at most before the halves swap, and at least (ticks); within this of her place, a mover is up (blocks). */
    static final int BOUND_MOST = 40, BOUND_LEAST = 20;
    static final double UP = 1.5;
    /** How far back from the doorway she slices (blocks), at most and at least; the angles off the wall she looks from, in turn. */
    static final double FAR = 2.5, NEAR = 1.5;
    static final double[] ANGLES = {25, 50, 75};

    /** He went through a doorway: where, which way, when; who follows him through it in what order, and who slices. */
    static final class Through {
        final BlockPos door;
        /** The way through it, from the side he came from: along the doorway's own axis, length 1. */
        final Vec3 way;
        final long at;
        final List<UUID> queue = new ArrayList<>();
        final Map<UUID, Vec3> waitAt = new HashMap<>();
        /** Those through (once through, through: a step back does not put one in the queue again). */
        final Set<UUID> through = new HashSet<>();
        @Nullable UUID slicer;
        final List<Vec3> steps = new ArrayList<>();

        Through(BlockPos door, Vec3 way, long at) {
            this.door = door.immutable();
            this.way = way;
            this.at = at;
        }

        Vec3 middle() {
            return Vec3.atBottomCenterOf(door);
        }

        /** How far {@code at} is past the doorway, along the way through (negative: not through). */
        double past(Vec3 at) {
            Vec3 d = at.subtract(middle());
            return d.x * way.x + d.z * way.z;
        }
    }

    /** He is in a doorway, come from one side of it: where, and the way through from that side. */
    private record Entering(BlockPos door, Vec3 way) {}

    /** A corridor's bounds: which half moves, since when, where the others hold. */
    static final class Bounds {
        int phase;
        long phaseAt;
        final Map<UUID, Vec3> holdAt = new HashMap<>();
    }

    final Map<UUID, Through> through = new HashMap<>();
    final Map<UUID, Bounds> bounds = new HashMap<>();
    /** Where each player was at the last round, and the doorway he is in, come from one side. */
    private final Map<UUID, Vec3> was = new HashMap<>();
    private final Map<UUID, Entering> entering = new HashMap<>();

    /**
     * Reads each player as he is now: through a doorway (from one side of it to the other since the last round, every
     * cell he crossed looked at, so a quick one is not missed), back out of one, or along a corridor.
     *
     * @param following each player's companions following him in the formation, as the brain has them this round
     */
    void round(SquadBrain brain, Map<UUID, List<CompanionEntity>> following, long now) {
        for (ServerPlayer p : brain.players) {
            UUID pid = p.getUUID();
            Leader l = brain.leaderOf(pid);
            Vec3 at = p.position(), before = was.put(pid, at);
            // Gone further than one goes on foot between two rounds (teleported, respawned, a pearl): no way between to look
            // along for doorways (its blocks may not even be loaded), and no doorway they are following him through.
            if (before != null && Math.hypot(at.x - before.x, at.z - before.z) > JUMP) {
                before = null;
                entering.remove(pid);
                through.remove(pid);
            }
            Through t = through.get(pid);
            if (t != null) {
                // Back out of it: they follow him as before. All through and he gone on, or waited for too long: so too.
                boolean all = t.queue.stream().allMatch(id -> done(brain, t, id));
                if (t.past(at) < -OUT || all && at.distanceTo(t.middle()) > GONE || !all && now - t.at > THROUGH_MOST) through.remove(pid);
            }
            if (before != null && l != null) crossing(brain, p, before, at, following.getOrDefault(pid, List.of()), now);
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
        was.keySet().removeIf(id -> brain.players.stream().noneMatch(p -> p.getUUID().equals(id)));
        entering.keySet().removeIf(id -> brain.players.stream().noneMatch(p -> p.getUUID().equals(id)));
    }

    /**
     * Whether {@code p} went through a doorway going from {@code from} to {@code to}: the first doorway under a roof on his
     * way (or the one he was in), entered from one side and left by the other. A Through begins then, unless one is still
     * being followed through.
     */
    private void crossing(SquadBrain brain, ServerPlayer p, Vec3 from, Vec3 to, List<CompanionEntity> his, long now) {
        UUID pid = p.getUUID();
        Entering in = entering.get(pid);
        if (in == null) {
            Vec3 d = to.subtract(from);
            double len = Math.hypot(d.x, d.z);
            int steps = Math.max(1, (int) Math.ceil(len / 0.25));
            for (int i = 0; i <= steps && in == null; i++) {
                Vec3 s = from.add(d.scale((double) i / steps));
                BlockPos cell = BlockPos.containing(s.x, s.y + 0.1, s.z);
                if (!Terrain.doorway(brain.level, cell)) continue;
                Direction.Axis axis = Terrain.throughAxis(brain.level, cell);
                if (axis == null || !indoors(brain, cell, axis)) continue;
                Vec3 unit = axis == Direction.Axis.X ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1);
                Vec3 mid = Vec3.atBottomCenterOf(cell);
                // From the side he came from.
                double side = from.subtract(mid).dot(unit);
                if (Math.abs(side) < 1e-3) side = -d.dot(unit);
                if (Math.abs(side) < 1e-3) continue;
                in = new Entering(cell.immutable(), unit.scale(side < 0 ? 1 : -1));
            }
            if (in == null) return;
            entering.put(pid, in);
        }
        Vec3 mid = Vec3.atBottomCenterOf(in.door());
        double now2 = to.subtract(mid).dot(in.way());
        if (now2 < -OUT) {
            // A look in and back: no going through.
            entering.remove(pid);
            return;
        }
        if (now2 <= OUT) return; // in it still
        entering.remove(pid);
        Through old = through.get(pid);
        if (old != null && old.queue.stream().anyMatch(id -> !done(brain, old, id))) return; // still following him through the last
        Through t = new Through(in.door(), in.way(), now);
        // Who follows him through, in order: the nearest the doorway first, the one on the rear last. One close on his heels,
        // in the doorway with him already, goes on through with him.
        List<CompanionEntity> queue = new ArrayList<>();
        for (CompanionEntity c : his) if (Duty.canAct(c) && t.past(c.position()) < -PAST) queue.add(c);
        queue.sort(Comparator.comparingInt((CompanionEntity c) -> rear(brain, c) ? 1 : 0).thenComparingDouble(c -> c.position().distanceToSqr(t.middle())));
        for (CompanionEntity c : queue) t.queue.add(c.getUUID());
        if (!t.queue.isEmpty()) through.put(pid, t);
    }

    /**
     * Whether the doorway at {@code cell}, through along {@code axis}, is indoors: a roof over one side of it or the other
     * (over the doorway itself is only the wall's top).
     */
    private static boolean indoors(SquadBrain brain, BlockPos cell, Direction.Axis axis) {
        Direction way = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        return Terrain.roofed(brain.level, cell.relative(way)) || Terrain.roofed(brain.level, cell.relative(way.getOpposite()));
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

    /** Whether {@code id} is through the doorway (and stays so: a step back does not undo it), or cannot go through. */
    private static boolean done(SquadBrain brain, Through t, UUID id) {
        if (t.through.contains(id)) return true;
        for (CompanionEntity c : brain.members) {
            if (!c.getUUID().equals(id)) continue;
            if (t.past(c.position()) > PAST) {
                t.through.add(id);
                return true;
            }
            return !Duty.canAct(c);
        }
        return true;
    }

    /**
     * {@code c}'s place in her player's formation, as indoors has it: through a doorway after him one at a time (till her
     * turn waiting out of the doorway's way, the rear watcher facing back; the first slicing the pie), once through staying
     * through; or along a corridor by bounds (not while they go through a doorway).
     */
    Job adjust(SquadBrain brain, CompanionEntity c, Job job, List<CompanionEntity> his, long now) {
        if (job.kind() != Job.Kind.FORMATION || job.leader() == null) return job;
        Through t = through.get(job.leader());
        if (t != null) {
            UUID id = c.getUUID();
            boolean queued = t.queue.contains(id);
            if (queued && !done(brain, t, id)) {
                UUID head = null;
                for (UUID q : t.queue) {
                    if (!done(brain, t, q)) {
                        head = q;
                        break;
                    }
                }
                if (!id.equals(head)) {
                    // Her turn to come: out of the doorway's way, watching it; the last watching back the way they came.
                    Vec3 wait = t.waitAt.computeIfAbsent(id, k -> waitSpot(brain, t, c));
                    boolean last = t.queue.getLast().equals(id);
                    return holding(job, wait, last ? Formation.yaw(t.way.scale(-1)) : SquadBrain.yawOf(wait, t.middle()));
                }
                t.waitAt.remove(id);
                job = inside(t, job);
                // The first through slices the pie, if she is not in the doorway already.
                if (t.slicer == null && t.past(c.position()) < -0.5) {
                    t.slicer = id;
                    steps(brain, t, c);
                }
                if (!id.equals(t.slicer)) return job;
                // Her place (just inside at the nearest) is where she goes at the last; the doorway and the steps are the brain's.
                return new Job(Job.Kind.PIE, "pie|" + t.door.asLong() + "|" + id, job.leader(), job.anchor(), Formation.yaw(t.way), null, job.slot(), false,
                        Halt.MOVING, true);
            }
            // Through, she stays through.
            if (queued) job = inside(t, job);
            // No bounds while they go through.
            if (t.queue.stream().anyMatch(q -> !done(brain, t, q))) return job;
        }
        Bounds b = bounds.get(job.leader());
        if (b != null && his.size() >= 2 && job.halt() == Halt.MOVING) return bound(b, c, job, his, now);
        return job;
    }

    /** Her place, if it is not past the doorway (he halted just inside, say), taken just inside it: through, she stays through. */
    private static Job inside(Through t, Job job) {
        double past = t.past(job.anchor());
        if (past >= PAST + 0.4) return job;
        return job.at(job.anchor().add(t.way.scale(PAST + 0.9 - past)), job.yaw(), job.halt());
    }

    /**
     * Where the first through slices the pie from: on her side of the doorway's line, before it, at {@link #ANGLES} off
     * the wall, {@link #FAR} back (nearer where there is no room, down to {@link #NEAR}); none past it.
     */
    private static void steps(SquadBrain brain, Through t, CompanionEntity her) {
        Vec3 door = t.middle(), across = Formation.right(t.way);
        double side = Math.signum(across.dot(her.position().subtract(door)));
        if (side == 0) side = 1;
        t.steps.clear();
        for (double angle : ANGLES) {
            double a = Math.toRadians(angle);
            for (double r = FAR; r >= NEAR; r -= 0.5) {
                Vec3 p = door.subtract(t.way.scale(r * Math.sin(a))).add(across.scale(side * r * Math.cos(a)));
                BlockPos cell = BlockPos.containing(p.x, door.y + 0.1, p.z);
                Vec3 step = Vec3.atBottomCenterOf(cell);
                if (Terrain.standable(her, cell) && !Terrain.doorway(brain.level, cell) && t.past(step) < 0) {
                    t.steps.add(step);
                    break;
                }
            }
        }
    }

    /** The doorway {@code her} slices the pie at (its middle at the feet) and her steps; null when she is not the one to. */
    @Nullable Pie pie(UUID leader, UUID her) {
        Through t = through.get(leader);
        return t == null || !her.equals(t.slicer) ? null : new Pie(t.middle(), t.way, List.copyOf(t.steps));
    }

    /** A doorway to slice the pie at: its middle at the feet, the way through it, and the steps to look through it from, in turn. */
    public record Pie(Vec3 door, Vec3 way, List<Vec3> steps) {}

    /** Where one waits her turn at a doorway: where she is, unless she is in the doorway's way; then two back from it. */
    private static Vec3 waitSpot(SquadBrain brain, Through t, CompanionEntity c) {
        BlockPos at = c.blockPosition();
        if (Terrain.doorway(brain.level, at) || Terrain.beforeDoorway(brain.level, at) || t.past(c.position()) > -1) {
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

    /** For tests' messages: the doorway they follow him through, its queue and who is through. */
    String describe(UUID leader) {
        Through t = through.get(leader);
        if (t == null) return "no through" + (entering.containsKey(leader) ? " (in a doorway)" : "");
        StringBuilder s = new StringBuilder("through " + t.door.toShortString() + " way " + t.way + " slicer " + (t.slicer == null ? null : t.slicer.toString().substring(0, 4))
                + " steps " + t.steps.size());
        for (UUID id : t.queue) s.append(" | ").append(id.toString(), 0, 4).append(t.through.contains(id) ? " through" : "");
        return s.toString();
    }

    /** For tests: who follows {@code leader} through a doorway now, in order (none: no doorway). */
    List<UUID> queue(UUID leader) {
        Through t = through.get(leader);
        return t == null ? List.of() : List.copyOf(t.queue);
    }

    /** For tests: whether {@code leader}'s companions are following him through a doorway now. */
    boolean goingThrough(UUID leader) {
        return through.containsKey(leader);
    }
}
