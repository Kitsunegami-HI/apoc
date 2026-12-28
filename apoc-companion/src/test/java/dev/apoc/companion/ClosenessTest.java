package dev.apoc.companion;

import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.bond.Together.Pose;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClosenessTest {
    @Test void aBoundaryIsNotBoughtWithAffection() {
        for (var c : Closeness.values()) {
            for (Pose part : new Pose[]{Pose.EAR, Pose.TAIL}) {
                assertEquals(Reply.STARTLED, c.respond(part, new Bond(99, 0, 30, 0, Map.of()), 0));
                assertEquals(Reply.DECLINE, c.respond(part, new Bond(99, 99, -9, 0, Map.of()), 0));
                assertEquals(Reply.GENTLE, c.respond(part, new Bond(30, 40, 0, 0, Map.of()), 0));
                assertEquals(Reply.PLAYFUL, c.respond(part, new Bond(30, 40, 10, 0, Map.of()), 0));
            }
            assertEquals(Pose.NONE, c.proposal(Bond.NEW, 0));
        }
        var b = new Bond(20, 16, 0, 0, Map.of());
        assertTrue(Closeness.UZUKI_AKARI.respond(Pose.TAIL, b, 0).accepts());
        assertFalse(Closeness.UZUKI_AKARI.respond(Pose.EAR, b, 0).accepts());
        assertTrue(Closeness.HAIBARA_YUI.respond(Pose.EAR, b, 0).accepts());
        assertFalse(Closeness.HAIBARA_YUI.respond(Pose.TAIL, b, 0).accepts());
    }
}
