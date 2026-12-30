package dev.apoc.companion.bond;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class SofaTest {
    @Test void mirroredCushionsAlwaysLeaveOneFullBlockBetweenCentres() {
        for (var facing : Direction.Plane.HORIZONTAL) {
            var root = new BlockPos(-1, 64, 15);
            var s = new Sofa.Cushion(root, root.relative(facing.getCounterClockWise()), facing);
            assertEquals(s,s.beside().beside());
            assertEquals(-s.side(),s.beside().side());
            assertEquals(1,s.feet().distanceTo(s.beside().feet()),1e-6);
            assertEquals(64.5625,s.feet().y,1e-6);
            assertEquals(s.pos().relative(facing),BlockPos.containing(s.entry()));
        }
    }
    @Test void observantAndPlayfulCompanionsSettleAtDifferentRates() {
        var warm=new Bond(34,36,8,300,Map.of());
        var quiet=new Bond(17,13,-2,300,Map.of());
        for (Closeness character : Closeness.values()) {
            assertTrue(Sofa.delay(character,warm,300)<Sofa.delay(character,quiet,300));
            assertTrue(Sofa.delay(character,warm,300)>=20);
        }
        assertTrue(Sofa.delay(Closeness.MAKINO_HARU,warm,300)<Sofa.delay(Closeness.NEKOYASHIKI,warm,300));
    }
    @Test void sofaNeverReusesAStandingGesture() {
        var s=Together.stamp(4300,Together.Pose.SOFA,Closeness.Reply.GENTLE) | 256L;
        assertEquals(Together.Pose.SOFA,Together.part(s));
        assertFalse(Together.Pose.SOFA.paired());
        assertTrue(Together.opposite(s));
        assertEquals(9,Together.age(s,4309));
    }
}
