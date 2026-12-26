package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Squads;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Guard assignments have to be usable, not merely present on the board. */
public final class WorkCover {
    private WorkCover() {}

    private static boolean working(CompanionEntity c, Job job) {
        if (job.kind() == Job.Kind.FIGHT) return c.body().fight().medicating();
        return switch (job.kind()) {
            case SEARCH, HELP_UP, TREAT, RESCUE, DRAG, CLEAR, REPAIR, RELOAD -> true;
            default -> false;
        };
    }

    public static boolean ready(CompanionEntity guard) {
        var gun = guard.firearm();
        return Duty.free(guard) && guard.isAlive() && !guard.isRemoved() && !guard.body().tending() && !guard.body().fight().medicating()
                && !guard.body().holster().switching() && !guard.body().fight().reloadingNow()
                && !guard.body().fight().clearing() && !guard.body().fight().pinned()
                && gun != null && !Jams.jammed(guard) && !Guns.wornOut(guard.getMainHandItem())
                && gun.loaded(guard);
    }

    public static boolean covers(CompanionEntity guard, CompanionEntity worker, SquadBrain brain, long now) {
        if (guard == worker || !ready(guard) || guard.level() != worker.level() || guard.distanceToSqr(worker) > 100
                || !guard.hasLineOfSight(worker)) return false;
        if (!brain.fighting()) return true;
        if (!FireControl.mayFire(guard, brain, now)) return false;
        // A watcher who cannot see a known attacker cannot be counted on for live suppression.
        for (var threat : brain.board().known()) {
            if (threat.who().isAlive() && guard.hasLineOfSight(threat.who())
                    && guard.body().fight().firingLane(brain, threat.who())) return true;
        }
        return false;
    }

    /** A nearby actual shooter can also relieve a medic when a dedicated guard is unavailable. */
    static void assign(SquadBrain brain, List<CompanionEntity> members, Map<UUID,Job> jobs,
                       Map<UUID,CompanionEntity> guards, long now) {
        guards.clear();
        var used = new HashSet<UUID>();
        for (var c : members) {
            Job job = jobs.get(c.getUUID());
            if (job == null || !working(c, job) || c.getOwnerUUID() == null) continue;
            Orders owner = Squads.orders(c.getOwnerUUID());
            if (owner.focus(c.getUUID()) != null) continue;
            CompanionEntity best = null;
            double cost = Double.MAX_VALUE;
            for (var g : members) {
                Job candidate = jobs.get(g.getUUID());
                if (candidate == null || used.contains(g.getUUID()) || !c.getOwnerUUID().equals(g.getOwnerUUID())) continue;
                boolean dedicated = candidate.kind() == Job.Kind.COVER && candidate.about() != null
                        && (candidate.about().equals(job.about()) || candidate.about().equals(c.getUUID()));
                if (!dedicated && candidate.kind() != Job.Kind.FIGHT) continue;
                if (job.kind() == Job.Kind.SEARCH && job.about() != null && !job.about().equals(g.getUUID())) continue;
                double score = (dedicated ? 0 : 128) + g.distanceToSqr(c);
                if (score < cost && covers(g, c, brain, now)) {
                    best = g;
                    cost = score;
                }
            }
            if (best != null) {
                guards.put(c.getUUID(), best);
                used.add(best.getUUID());
            }
        }
    }

    public static boolean protectedWork(CompanionEntity c) {
        SquadBrain brain = SquadBrains.of(c);
        if (brain == null || c.getOwnerUUID() == null || !working(c, c.body().job())
                || Squads.orders(c.getOwnerUUID()).focus(c.getUUID()) != null) return false;
        var guard = brain.guardOf(c.getUUID());
        if (guard == null || FireControl.pointBlank(c, brain, c.level().getGameTime()) != null) return false;
        Job.Kind duty = guard.body().job().kind();
        return (duty == Job.Kind.COVER || duty == Job.Kind.FIGHT)
                && covers(guard, c, brain, c.level().getGameTime());
    }
}
