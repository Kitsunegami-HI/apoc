package dev.apoc.medical.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.apoc.lib.body.BodyPart;
import org.junit.jupiter.api.Test;

class PartTest {
    /** The parts are lib's, in the same order: where lib finds a shot struck is where medical books it. */
    @Test
    void sameAsLib() {
        assertEquals(BodyPart.values().length, Part.COUNT);
        for (Part p : Part.ALL) {
            assertEquals(p.name(), p.body().name());
            assertSame(p, Part.of(p.body()));
        }
    }
}
