package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class WalkableBoatsTest {
    @Test
    void withoutAProviderThereAreNone() {
        Vec3 at = new Vec3(3, 62.5, -7);
        assertTrue(WalkableBoats.ABSENT.near(null, at, 100).isEmpty());
        assertTrue(WalkableBoats.ABSENT.under(null).isEmpty());
        assertEquals(at, WalkableBoats.ABSENT.side(null, at));
        assertTrue(WalkableBoats.ABSENT.deck(null, null).isEmpty());
        assertTrue(WalkableBoats.ABSENT.way(null, at).isEmpty());
        assertFalse(WalkableBoats.ABSENT.force(null, null));
        WalkableBoats.ABSENT.hold(null, null, 0.6f);
        WalkableBoats.ABSENT.moor(null, at, 8);
    }
}
