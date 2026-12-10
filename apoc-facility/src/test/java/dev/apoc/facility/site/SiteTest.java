package dev.apoc.facility.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

final class SiteTest {
    private static final ResourceLocation WORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation TOWER = ResourceLocation.fromNamespaceAndPath("apoc_facility", "watch_outpost");

    private static Site at(long seed, int x, int z) {
        return Site.of(seed, WORLD, TOWER, x, z, new BoundingBox(0, 60, 0, 20, 75, 18));
    }

    @Test
    void aBuildingIsCalledTheSameEachTime() {
        assertEquals(at(7, -3, 12), at(7, -3, 12));
        assertTrue(Site.isId(at(7, -3, 12).id()));
        assertFalse(Site.isId(ResourceLocation.fromNamespaceAndPath("apoc_facility", "bunker_04")));
    }

    /** 400 neighbours in two worlds: of some 220 000 names few come up twice. */
    @Test
    void buildingsAreCalledDifferently() {
        Set<String> names = new HashSet<>();
        Set<ResourceLocation> ids = new HashSet<>();
        for (int x = 0; x < 20; x++) {
            for (int z = 0; z < 20; z++) {
                for (long seed = 0; seed < 2; seed++) {
                    Site site = at(seed, x * 12, z * 12 - 100);
                    assertTrue(site.name().matches("[A-Z][0-9][A-Z]-[0-9]{2}"), site.name());
                    names.add(site.name());
                    ids.add(site.id());
                }
            }
        }
        assertTrue(names.size() >= 780, names.size() + " names for 800 buildings");
        assertEquals(400, ids.size());
    }

    @Test
    void itIsAsFarAsItsNearestBlock() {
        Site site = at(1, 0, 0);
        assertEquals(0, site.distanceSqr(new BlockPos(5, 62, 18)));
        assertEquals(9 + 16, site.distanceSqr(new BlockPos(23, 60, -4)));
        assertEquals(4, site.distanceSqr(new BlockPos(10, 77, 10)));
    }
}
