package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.map.Silhouette;
import dev.apoc.map.TestSilhouettes;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FarSilhouettesTest {
    private static List<float[]> faces(Silhouette s) {
        List<float[]> vertices = new ArrayList<>();
        FarSilhouettes.emit(s, (x, y, z, rgb, alpha, nx, ny, nz) -> vertices.add(new float[]{x, y, z, nx, ny, nz}));
        assertEquals(0, vertices.size() % 4);
        return vertices;
    }

    @Test
    void aLoneColumnIsABox() {
        // Blocks 64 to 67 over a floor of 60: from 4 to 8 above the silhouette's corner.
        List<float[]> v = faces(TestSilhouettes.of(1, 1, (x, z) -> new int[]{64, 67}));
        assertEquals(6 * 4, v.size());
        for (float[] p : v) {
            assertTrue((p[0] == 0 || p[0] == 2) && (p[1] == 4 || p[1] == 8) && (p[2] == 0 || p[2] == 2), java.util.Arrays.toString(p));
            // Each corner lies on the side its normal points to.
            float out = (p[0] - 1) * p[3] + (p[1] - 6) / 2 * p[4] + (p[2] - 1) * p[5];
            assertEquals(1, out, 1e-6);
        }
    }

    @Test
    void sidesBetweenEqualColumnsAreLeftOut() {
        assertEquals((6 + 6 - 2) * 4, faces(TestSilhouettes.of(2, 1, (x, z) -> new int[]{64, 67})).size());
        // The taller one's side shows above the other; the shorter one's is hidden.
        Silhouette steps = TestSilhouettes.of(2, 1, (x, z) -> x == 0 ? new int[]{64, 67} : new int[]{64, 80});
        assertFalse(FarSilhouettes.shows(steps, 0, 0, 1, 0));
        assertTrue(FarSilhouettes.shows(steps, 1, 0, 0, 0));
        assertEquals((6 + 6 - 1) * 4, faces(steps).size());
    }

    @Test
    void emptyColumnsDrawNothing() {
        assertEquals(0, faces(TestSilhouettes.of(4, 4, (x, z) -> null)).size());
        // A gap: both sides facing it show.
        assertEquals(12 * 4, faces(TestSilhouettes.of(3, 1, (x, z) -> x == 1 ? null : new int[]{64, 67})).size());
    }
}
