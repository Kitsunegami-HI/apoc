package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Ping;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.Target;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** One player's orders as the squad brain reads them: per slot, the squad's, and those to one companion since. */
class OrdersTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), ENEMY = UUID.randomUUID(), OTHER = UUID.randomUUID();

    private static Target on(UUID entity) {
        return new Target(Vec3.ZERO, null, null, entity);
    }

    @Test
    void theyStartFollowingOnMyLead() {
        Orders o = new Orders();
        assertEquals(Engagement.ON_MY_LEAD, o.engagement());
        assertEquals(OrderKind.FOLLOW, o.standing(A).kind());
        assertNull(o.focus(A));
        assertNull(o.help(A));
        assertNull(o.selected());
    }

    @Test
    void anOrderToOneIsHersAlone() {
        Orders o = new Orders();
        Order hold = new Order(OrderKind.HOLD, null, A, 10);
        o.give(hold);
        assertSame(hold, o.standing(A));
        assertEquals(OrderKind.FOLLOW, o.standing(B).kind());
    }

    @Test
    void anOrderToAllReplacesThoseToOneInItsSlotOnly() {
        Orders o = new Orders();
        o.give(new Order(OrderKind.HOLD, null, A, 10));
        Order focus = new Order(OrderKind.FOCUS_FIRE, on(ENEMY), A, 11);
        o.give(focus);
        Order regroup = new Order(OrderKind.REGROUP, null, null, 12);
        o.give(regroup);
        assertSame(regroup, o.standing(A), "her own hold outlived the squad's regroup");
        assertSame(regroup, o.standing(B));
        assertSame(focus, o.focus(A), "the regroup ended her focus, which is another slot");
        assertNull(o.focus(B));
    }

    @Test
    void slotsStandApart() {
        Orders o = new Orders();
        Order hold = new Order(OrderKind.HOLD, null, null, 1);
        Order focus = new Order(OrderKind.FOCUS_FIRE, on(ENEMY), null, 2);
        Order help = new Order(OrderKind.HELP_UP, on(OTHER), null, 3);
        o.give(hold);
        o.give(focus);
        o.give(help);
        assertSame(hold, o.standing(A));
        assertSame(focus, o.focus(A));
        assertSame(help, o.help(A));
    }

    @Test
    void ordersAboutTheDeadEnd() {
        Orders o = new Orders();
        o.give(new Order(OrderKind.FOCUS_FIRE, on(ENEMY), null, 1));
        o.give(new Order(OrderKind.FOCUS_FIRE, on(ENEMY), A, 2));
        o.give(new Order(OrderKind.HELP_UP, on(OTHER), B, 3));
        assertFalse(o.end(OTHER, OrderKind.Slot.FOCUS), "no focus on that one");
        assertTrue(o.end(ENEMY, OrderKind.Slot.FOCUS));
        assertNull(o.focus(A));
        assertNull(o.focus(B));
        assertTrue(o.end(OTHER, OrderKind.Slot.HELP));
        assertNull(o.help(B));
    }

    @Test
    void theRuleIsOneAtATime() {
        Orders o = new Orders();
        assertTrue(o.engage(Engagement.FREE_FIRE));
        assertFalse(o.engage(Engagement.FREE_FIRE));
        assertEquals(Engagement.FREE_FIRE, o.engagement());
        o.engage(Engagement.HOLD_FIRE);
        assertEquals(Engagement.HOLD_FIRE, o.engagement());
    }

    @Test
    void aPingLastsItsTimeAndANewOneTakesItsPlace() {
        Orders o = new Orders();
        Ping first = new Ping(PingKind.GROUND, Target.at(Vec3.ZERO), OrderKind.MOVE_TO, 100, 300);
        o.ping(first);
        assertSame(first, o.ping(299));
        Ping second = new Ping(PingKind.ENEMY, on(ENEMY), OrderKind.FOCUS_FIRE, 150, 350);
        o.ping(second);
        assertSame(second, o.ping(200));
        assertNull(o.ping(350), "gone at its time");
    }

    /** An order to lie down is hers alone: one to the squad is no order; another order to her, or to all, ends hers; one to another does not. */
    @Test
    void anOrderToLieDownEndsWithTheNextThatReachesHer() {
        Orders o = new Orders();
        Target bed = new Target(Vec3.ZERO, net.minecraft.core.BlockPos.ZERO, null, null);
        o.give(new Order(OrderKind.LIE_DOWN, bed, null, 5));
        assertNull(o.bed(A), "an order to lie down for the whole squad was kept");
        Order lie = new Order(OrderKind.LIE_DOWN, bed, A, 10);
        o.give(lie);
        assertSame(lie, o.bed(A));
        assertEquals(OrderKind.FOLLOW, o.standing(A).kind(), "lying down took the place of where she is to be");
        o.give(new Order(OrderKind.HOLD, null, B, 11));
        assertSame(lie, o.bed(A), "an order to another ended hers");
        o.give(new Order(OrderKind.FOCUS_FIRE, on(ENEMY), null, 12));
        assertNull(o.bed(A), "an order to all (of another slot) did not end hers");
        o.give(lie);
        o.give(new Order(OrderKind.HOLD, null, A, 13));
        assertNull(o.bed(A), "an order to her did not end hers");
        o.give(lie);
        assertTrue(o.bedDone(A));
        assertNull(o.bed(A));
        assertFalse(o.bedDone(A), "done twice");
    }
}
