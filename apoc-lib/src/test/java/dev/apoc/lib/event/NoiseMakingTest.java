package dev.apoc.lib.event;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.lib.ApocLib;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** Lib 1.40.0: how loud a noise comes out, by all that make it louder or quieter. */
class NoiseMakingTest {
    private static NoiseEvent.Making making() {
        return new NoiseEvent.Making(null, Vec3.ZERO, 8, ApocLib.id("sprint"), null);
    }

    @Test
    void leftAloneItIsAsLoudAsItWasMade() {
        assertEquals(8, making().loudness());
    }

    @Test
    void whatChangesItMultiplies() {
        NoiseEvent.Making noise = making();
        noise.scale(1.5f);
        noise.scale(0.5f);
        assertEquals(6, noise.loudness(), 1e-6);
    }

    @Test
    void nothingMakesItLessThanSilent() {
        NoiseEvent.Making noise = making();
        noise.scale(-2);
        assertEquals(0, noise.loudness());
        noise.scale(3);
        assertEquals(0, noise.loudness());
    }
}
