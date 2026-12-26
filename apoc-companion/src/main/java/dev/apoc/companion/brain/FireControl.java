package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Squads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;

/**
 * Whom a companion may fire at now, by her player's rule of engagement (design doc: companions, squad AI, 交战规则):
 * <ul>
 *   <li>Whatever the rule, one of the enemies within {@link #POINT_BLANK}: she fires to save herself.</li>
 *   <li>Free fire: the enemies she sees, the one he marked for focus first, then whom he fired at, then the nearest.</li>
 *   <li>On my lead (the default): none until he has fired, or the squad has been seen or hit; then as free fire. One he
 *   marked for focus she may fire on at once: marking it is his lead.</li>
 *   <li>Hold fire: none but to save herself.</li>
 *   <li>Whatever the rule, going into a room and clearing it: as free fire, what is in her sector first.</li>
 * </ul>
 * The enemies she sees: those her squad knows of ({@link Blackboard}) in her line of sight and her gun's reach; with no
 * squad about her (off duty, her owner away), only those that close on her.
 */
public final class FireControl {
    /** Within this, she fires whatever the rule (blocks). */
    public static final double POINT_BLANK = 4.5;
    /** How long whom her player fired at stays the one she fires at first (ticks). */
    static final int HIS_TARGET = 200;
    /** The furthest she fires at (blocks). */
    static final double FURTHEST = 64;

    private FireControl() {}

    public static boolean silent(CompanionEntity her) {
        return her.getOwnerUUID() != null && Squads.orders(her.getOwnerUUID()).engagement() == Engagement.SILENT;
    }

    public static @Nullable LivingEntity target(CompanionEntity her) {
        if (silent(her)) return null;
        long now = her.level().getGameTime();
        SquadBrain brain = SquadBrains.of(her);
        List<LivingEntity> seen = seen(her, brain, now);
        if (seen.isEmpty()) return null;
        LivingEntity nearest = seen.getFirst();
        if (her.distanceTo(nearest) <= POINT_BLANK) return nearest;
        UUID owner = her.getOwnerUUID();
        if (brain == null || owner == null) return null;
        Orders orders = Squads.orders(owner);
        Engagement rule = orders.engagement();
        // Going into a room and clearing it, she fires freely, first at what is in her sector (design doc: 实际做法：突入).
        if (brain.clearing(her.getUUID())) {
            Float sector = brain.sector(her.getUUID());
            if (sector != null) {
                for (LivingEntity e : seen) {
                    float to = SquadBrain.yawOf(her.position(), e.position());
                    if (Math.abs(Formation.wrap(to - sector)) <= Breaches.SECTOR) return e;
                }
            }
            return nearest;
        }
        if (rule.quiet()) return null;
        Order focus = orders.focus(her.getUUID());
        if (focus != null && focus.target() != null && focus.target().entity() != null) {
            for (LivingEntity e : seen) if (e.getUUID().equals(focus.target().entity())) return e;
        }
        if (rule == Engagement.ON_MY_LEAD && !brain.released(owner, now)) return null;
        Leader leader = brain.leaderOf(owner);
        UUID his = leader == null ? null : leader.target(now, HIS_TARGET);
        if (his != null) for (LivingEntity e : seen) if (e.getUUID().equals(his)) return e;
        UUID split = brain.board().target(her.getUUID());
        if (split != null) for (LivingEntity e : seen) if (e.getUUID().equals(split)) return e;
        return nearest;
    }

    /**
     * Whether the rule lets {@code her} fire at all now, beyond saving herself: free fire; on her player's lead once he has
     * fired, the squad has been seen or hit, or he marked one for focus; never holding fire.
     */
    public static boolean mayFire(CompanionEntity her, SquadBrain brain, long now) {
        UUID owner = her.getOwnerUUID();
        if (owner == null) return false;
        Orders orders = Squads.orders(owner);
        if (orders.engagement() == Engagement.SILENT) return false;
        if (brain.clearing(her.getUUID())) return true;
        return switch (orders.engagement()) {
            case FREE_FIRE -> true;
            case ON_MY_LEAD -> brain.released(owner, now) || focus(her, orders) != null;
            case HOLD_FIRE, SILENT -> false;
        };
    }

    private static @Nullable UUID focus(CompanionEntity her, Orders orders) {
        Order focus = orders.focus(her.getUUID());
        return focus != null && focus.target() != null ? focus.target().entity() : null;
    }

    /** The enemy nearest {@code her} within {@link #POINT_BLANK} that she sees: she fires at it whatever the rule. Null for none. */
    public static @Nullable LivingEntity pointBlank(CompanionEntity her, @Nullable SquadBrain brain, long now) {
        LivingEntity near = null;
        double best = POINT_BLANK * POINT_BLANK;
        for (LivingEntity e : her.level().getEntitiesOfClass(LivingEntity.class, her.getBoundingBox().inflate(POINT_BLANK), e -> e != her && her.enemy(e, brain, now))) {
            double d = her.distanceToSqr(e);
            if (d <= best && her.getSensing().hasLineOfSight(e)) {
                best = d;
                near = e;
            }
        }
        return near;
    }

    /**
     * Whom {@code her} fights in a fight, seen by her or not (from cover she peeks at it): one her player marked for focus,
     * else whom the brain gave her, else whom he fired at, else the nearest known. Null for none known.
     */
    public static @Nullable LivingEntity engage(CompanionEntity her, SquadBrain brain, long now) {
        UUID owner = her.getOwnerUUID();
        UUID marked = owner == null ? null : focus(her, Squads.orders(owner));
        for (UUID id : new UUID[] {marked, brain.board().target(her.getUUID()), owner == null || brain.leaderOf(owner) == null ? null : brain.leaderOf(owner).target(now, HIS_TARGET)}) {
            if (id == null) continue;
            Blackboard.Known k = brain.board().known(id);
            if (k != null && k.who().isAlive()) return k.who();
        }
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (Blackboard.Known k : brain.board().known()) {
            double d = k.at().distanceToSqr(her.position());
            if (k.who().isAlive() && d < best) {
                best = d;
                nearest = k.who();
            }
        }
        return nearest;
    }

    /** The enemies {@code her} sees now, nearest first. */
    static List<LivingEntity> seen(CompanionEntity her, @Nullable SquadBrain brain, long now) {
        double reach = Math.min(FURTHEST, Math.max(CompanionEntity.GUARD_RANGE, her.weapon().far));
        List<LivingEntity> out = new ArrayList<>();
        if (brain != null) {
            for (Blackboard.Known k : brain.board.threats.values()) {
                LivingEntity e = k.who();
                if (e.isAlive() && her.distanceToSqr(e) <= reach * reach && her.getSensing().hasLineOfSight(e)) out.add(e);
            }
        }
        // What has closed on her she knows of anyway, squad or not.
        for (LivingEntity e : her.level().getEntitiesOfClass(LivingEntity.class, her.getBoundingBox().inflate(POINT_BLANK),
                e -> e != her && !out.contains(e) && her.enemy(e, brain, now) && her.getSensing().hasLineOfSight(e))) {
            out.add(e);
        }
        out.sort(Comparator.comparingDouble(her::distanceToSqr));
        return out;
    }
}
