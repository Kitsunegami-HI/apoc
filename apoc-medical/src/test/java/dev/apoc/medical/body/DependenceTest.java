package dev.apoc.medical.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class DependenceTest {
    @Test
    void thresholdsDependOnWhichWayTheLevelWent() {
        Dependence d = new Dependence();
        List<String> classes = List.of("test");
        d.set("test", 39);
        assertEquals(1, d.strength(classes));
        d.take("test", 1);
        assertEquals(0.7f, d.strength(classes));
        d.advance(1200, kind -> false);
        assertEquals(39.5, d.all().get("test").level());
        d.advance(39 * 1200, kind -> false);
        assertEquals(0.7f, d.strength(classes));
        d.advance(1, kind -> false);
        assertEquals(1, d.strength(classes));
        d.set("test", 80);
        assertEquals(0.5f, d.strength(classes));
        d.take("test", 45);
        assertEquals(100, d.all().get("test").level());
        d.advance(200 * 1200, kind -> false);
        assertNull(d.highest());
    }

    @Test
    void eachClassHasItsOwnWithdrawalClock() {
        Dependence d = new Dependence();
        d.set("first", 50);
        d.set("second", 90);
        d.advance(6000, "second"::equals);
        assertEquals(1, d.withdrawal(kind -> false));
        d.take("first", 1);
        assertEquals(0, d.withdrawal(kind -> false));
        d.advance(6000, kind -> false);
        assertEquals(2, d.withdrawal(kind -> false));
        d.detox(25);
        assertEquals(1, d.withdrawal(kind -> false));
        assertEquals(0, d.withdrawal("first"::equals));
    }

    @Test
    void aCourseOutlastsTheLevelAndCopiesIndependently() {
        Dependence d = new Dependence();
        d.take("test", 5);
        d.detox(25);
        d.take("other", 20);
        Dependence copy = new Dependence();
        copy.copyFrom(d);
        d.advance(23999, kind -> false);
        assertNull(d.highest());
        assertEquals(0, d.strength(List.of("test")));
        d.advance(1, kind -> false);
        assertEquals("other", d.highest());
        assertEquals(1, d.strength(List.of("test")));
        assertEquals(0, copy.strength(List.of("test")));
    }
}
