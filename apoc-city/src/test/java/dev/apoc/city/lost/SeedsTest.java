package dev.apoc.city.lost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class SeedsTest {
    private static List<ChunkPos> centres(long seed, double chance) {
        List<ChunkPos> found = new ArrayList<>();
        for (int x = -200; x < 200; x++) for (int z = -200; z < 200; z++) if (Seeds.centre(seed, x, z, chance, Seeds.APART)) found.add(new ChunkPos(x, z));
        return found;
    }

    @Test
    void centresKeepApartAndFollowTheSeed() {
        List<ChunkPos> here = centres(5, 0.0006);
        assertTrue(here.size() > 40 && here.size() < 0.0006 * 400 * 400, here.size() + " towns");
        for (ChunkPos a : here) for (ChunkPos b : here) assertTrue(a.equals(b) || Math.hypot(a.x - b.x, a.z - b.z) >= Seeds.APART, a + " and " + b);
        assertEquals(here, centres(5, 0.0006));
        assertNotEquals(here, centres(6, 0.0006));
    }

    @Test
    void radiiAreWithinTheProfiles() {
        double sum = 0;
        for (int i = 0; i < 1000; i++) {
            float radius = Seeds.radius(5, i, -i, 110, 240);
            assertTrue(radius >= 110 && radius < 240, "a radius of " + radius);
            sum += radius;
        }
        assertEquals(175, sum / 1000, 5, "of all sizes alike");
        assertEquals(110, Seeds.radius(5, 1, 1, 110, 110), "one size only is no error");
    }
}
