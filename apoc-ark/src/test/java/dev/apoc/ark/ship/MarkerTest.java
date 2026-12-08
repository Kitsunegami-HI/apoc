package dev.apoc.ark.ship;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.apoc.ark.ApocArk;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class MarkerTest {
    @Test
    void readsIdAndFacing() {
        assertEquals(new ArkHull.Marker(ApocArk.id("arrivals"), Direction.NORTH), ArkHull.Marker.parse("apoc_ark:arrivals north"));
        assertEquals(new ArkHull.Marker(ApocArk.id("infirmary_bounds"), null), ArkHull.Marker.parse(" apoc_ark:infirmary_bounds "));
        assertEquals(ArkPoint.POD_BAY, ArkPoint.byId(ArkHull.Marker.parse("apoc_ark:pod_bay").id()).orElseThrow());
    }

    @Test
    void refusesWhatIsNotAMarker() {
        assertNull(ArkHull.Marker.parse(""));
        assertNull(ArkHull.Marker.parse("Not An Id"));
        assertNull(ArkHull.Marker.parse("apoc_ark:arrivals up"));
        assertNull(ArkHull.Marker.parse("apoc_ark:arrivals sideways"));
        assertNull(ArkHull.Marker.parse("apoc_ark:arrivals north extra"));
    }
}
