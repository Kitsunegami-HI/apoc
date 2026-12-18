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

    public static @Nullable LivingEntity target(CompanionEntity her) {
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
        if (rule == Engagement.HOLD_FIRE) return null;
        Order focus = orders.focus(her.getUUID());
        if (focus != null && focus.target() != null && focus.target().entity() != null) {
            for (LivingEntity e : seen) if (e.getUUID().equals(focus.target().entity())) return e;
        }
        if (rule == Engagement.ON_MY_LEAD && !brain.released(owner, now)) return null;
        Leader leader = brain.leaderOf(owner);
        UUID his = leader == null ? null : leader.target(now, HIS_TARGET);
        if (his != null) for (LivingEntity e : seen) if (e.getUUID().equals(his)) return e;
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
