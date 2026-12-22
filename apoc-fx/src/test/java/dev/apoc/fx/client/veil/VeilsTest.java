package dev.apoc.fx.client.veil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class VeilsTest {
    private static Veil at(double x, double radius) {
        return new Veil(new Vec3(x, 0, 0), radius, (eye, thin, light) -> {});
    }

    /** The furthest first, and none past where they end; one that is large may have its middle further off. */
    @Test
    void theFurthestComesFirst() {
        Veil near = at(3, 1), far = at(-50, 1), gone = at(Veils.FARTHEST + 5, 1), large = at(Veils.FARTHEST + 5, 10);
        assertEquals(List.of(large, far, near), Veils.inOrder(List.of(near, gone, far, large), Vec3.ZERO));
    }

    @Test
    void oneOfNoSizeOrNowhereIsNone() {
        assertTrue(at(1, 1).sound());
        assertFalse(at(1, 0).sound());
        assertFalse(at(Double.NaN, 1).sound());
        assertFalse(at(1, Double.POSITIVE_INFINITY).sound());
    }
}
