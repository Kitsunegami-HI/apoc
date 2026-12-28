package dev.apoc.companion.bond;

import dev.apoc.companion.bond.Together.Pose;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AttentionTest {
    @Test void onlyRepeatedTimeWithTheSameFriendCounts() {
        var a = new Attention();
        var p = UUID.randomUUID();
        var one = UUID.randomUUID();
        var two = UUID.randomUUID();
        assertFalse(a.observe(p, one, 2, 100));
        assertFalse(a.observe(p, one, 2, 111));
        assertFalse(a.observe(p, two, 2, 180));
        assertFalse(a.observe(p, two, 2, 2100));
        assertTrue(a.observe(p, two, 2, 2160));
        assertTrue(a.waiting(2190));
        assertFalse(a.waiting(4560));
        a.madeTime(p, 2200);
        assertFalse(a.waiting(2220));
        assertFalse(a.observe(p, two, 2, 2250));
        assertFalse(a.observe(p, two, 2, 2310));
        assertFalse(a.observe(UUID.randomUUID(), two, 2, 2600));
    }

    @Test void trustMoodAndStyleChangeTheBidButNotTheScores() {
        var bond = new Bond(30, 25, 1, 0, Map.of());
        assertEquals(0, Attention.turns(Closeness.SENRYOU, Bond.NEW, 0));
        assertEquals(3, Attention.turns(Closeness.NEKOYASHIKI, bond, 0));
        assertEquals(2, Attention.turns(Closeness.MAKINO_HARU, bond, 0));
        assertEquals(0, Attention.turns(Closeness.MAKINO_HARU, new Bond(90, 55, -20, 0, Map.of()), 0));
        var a = new Attention();
        var p = UUID.randomUUID();
        var one = UUID.randomUUID();
        a.observe(p, one, 2, 100);
        a.observe(p, one, 2, 200);
        assertEquals(Pose.HUG, a.bid(Closeness.MAKINO_HARU, bond, 270));
        assertEquals(Pose.NONE, a.bid(Closeness.NEKOYASHIKI, bond, 270));
        assertEquals(Pose.LEAN, a.bid(Closeness.NEKOYASHIKI, bond, 395));
        a.offered();
        assertEquals(Pose.NONE, a.bid(Closeness.MAKINO_HARU, bond, 600));
        assertEquals(30, bond.affection());
    }
}
