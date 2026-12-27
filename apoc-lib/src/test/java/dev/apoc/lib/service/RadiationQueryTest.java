package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class RadiationQueryTest {
    @Test
    void withoutAProviderThereIsNone() {
        assertEquals(0, RadiationQuery.ABSENT.at(null, Vec3.ZERO));
        assertEquals(0, RadiationQuery.ABSENT.most(null, Vec3.ZERO));
    }

    @Test
    void whatNeverFlaresIsAtItsMostNow() {
        RadiationQuery steady = (level, pos) -> 3;
        assertEquals(3, steady.most(null, Vec3.ZERO));
    }
}
