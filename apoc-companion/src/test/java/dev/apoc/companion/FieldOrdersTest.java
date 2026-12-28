package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.*;

import dev.apoc.companion.squad.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FieldOrdersTest {
    @Test void groupsStayTogether() {
        var cases = List.of(List.of(1),List.of(2),List.of(3),List.of(2,2),List.of(2,3),List.of(2,2,2));
        for (int n=1; n<=6; n++) {
            List<Integer> groups = new ArrayList<>();
            for (int k=n; k>0; k-=FieldTrips.groupSize(k)) groups.add(FieldTrips.groupSize(k));
            assertEquals(cases.get(n-1), groups);
        }
    }

    @Test void budgets() {
        assertEquals(40,FieldTrips.threshold(1,4));
        assertEquals(80,FieldTrips.threshold(1,2));
        assertEquals(150,FieldTrips.threshold(1,1));
        assertEquals(20,FieldTrips.threshold(0,8));
        assertEquals(300,FieldTrips.threshold(2,1));
    }

    @Test void ordersAreReachableAndDoNotMoveTheOldSlots() {
        for (var kind : PingKind.values()) {
            var fields = Wheel.field(kind);
            for (var entry : fields) if (entry != null) assertTrue(Wheel.offers(kind,entry));
            assertEquals(WheelEntry.SEARCH_FOLLOW,fields[Wheel.SECOND]);
            assertEquals(WheelEntry.SEARCH_STOP,fields[Wheel.THIRD]);
            assertEquals(kind == PingKind.GROUND,Wheel.offers(kind, WheelEntry.SEARCH_AREA));
            assertEquals(WheelEntry.REGROUP,fields[5]);
            assertEquals(Engagement.SILENT,fields[Wheel.FIFTH].engagement());
            assertTrue(Engagement.SILENT.quiet());
        }
    }
}
