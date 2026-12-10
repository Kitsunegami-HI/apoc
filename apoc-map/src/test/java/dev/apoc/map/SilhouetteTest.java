package dev.apoc.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.Test;

class SilhouetteTest {
    /** A 5 × 4 block box (3 × 2 columns): one column of four blocks, one of a single block, the rest empty. */
    private static Silhouette sample() {
        Silhouette.Builder b = new Silhouette.Builder(new BoundingBox(-3, 60, 10, 1, 90, 13));
        b.column(-3, 10, 70, 75, MapColor.GOLD);
        b.column(-2, 10, 66, 72, MapColor.STONE);
        b.column(-3, 11, 68, 88, MapColor.WATER);
        b.column(1, 13, -5, -5, MapColor.GRASS);
        return b.build(7);
    }

    @Test
    void blocksGatherIntoColumns() {
        Silhouette s = sample();
        assertEquals(3, s.cellsX(), "an odd width rounds up");
        assertEquals(2, s.cellsZ());
        assertEquals(66, s.bottom(0, 0), "the lowest of the column's blocks");
        assertEquals(88, s.top(0, 0), "the highest");
        assertEquals(MapColor.STONE.id, s.colour(0, 0), "the colour seen from below: the lowest block's");
        assertEquals(-5, s.bottom(2, 1));
        assertEquals(-5, s.top(2, 1));
        assertTrue(s.empty(1, 0) && s.empty(0, 1));
        assertEquals(2, s.filled());
    }

    @Test
    void encodingKeepsEverything() throws IOException {
        Silhouette s = sample(), back = Silhouette.decode(s.encode());
        assertTrue(back.sameShape(s));
        assertEquals(7, back.version());
        assertEquals(8, s.withVersion(8).version());
        assertTrue(s.withVersion(8).sameShape(s), "versions aside");
        Silhouette.Builder other = new Silhouette.Builder(new BoundingBox(-3, 60, 10, 1, 90, 13));
        assertFalse(other.build(7).sameShape(s));
    }

    @Test
    void anythingElseIsRefused() {
        byte[] good = sample().encode();
        assertThrows(IOException.class, () -> Silhouette.decode(new byte[0]));
        assertThrows(IOException.class, () -> Silhouette.decode(new byte[]{1, 2, 3, 4}));
        assertThrows(IOException.class, () -> Silhouette.decode(Arrays.copyOf(good, good.length / 2)));
        // The largest box there may be still reads; nothing that says it is larger gets as far as being allocated.
        assertEquals(256, new Silhouette.Builder(new BoundingBox(0, 0, 0, 511, 10, 511)).build(1).cellsX());
        byte[] huge = new Silhouette.Builder(new BoundingBox(0, 0, 0, 513, 10, 3)).build(1).encode();
        assertThrows(IOException.class, () -> Silhouette.decode(huge));
    }

    @Test
    void idsStayInsideTheirFolder() {
        assertTrue(Silhouettes.fileable(ResourceLocation.parse("apoc_ark:hull")));
        assertTrue(Silhouettes.fileable(ResourceLocation.parse("apoc_ark:hulls/first.v2")));
        for (String bad : new String[]{"apoc_ark:../hull", "apoc_ark:a/../../hull", "apoc_ark:/hull", "apoc_ark:hull/", "apoc_ark:a//b", "..:hull", "apoc_ark:.hull"}) {
            assertFalse(Silhouettes.fileable(ResourceLocation.parse(bad)), bad);
        }
    }
}
