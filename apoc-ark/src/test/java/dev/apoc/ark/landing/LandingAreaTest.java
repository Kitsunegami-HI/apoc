package dev.apoc.ark.landing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.ark.ArkConfig;
import dev.apoc.map.TerrainSummary;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class LandingAreaTest {
    /** The widest landing area the config allows is surveyed in one go, wherever it lies across chunk lines. */
    @Test
    void theWidestAreaIsSurveyedInOneGo() {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                LandingArea area = new LandingArea(Level.OVERWORLD, x, z, ArkConfig.MAX_LANDING_RADIUS);
                assertTrue(area.chunkCount() <= TerrainSummary.MAX_SURVEY_CHUNKS,
                        area + " reaches into " + area.chunkCount() + " chunks, more than apoc-map surveys at a time");
            }
        }
    }

    @Test
    void anchorsAreMovedInFromTheEdgeOfTheWorld() {
        LandingArea edge = LandingArea.around(Level.OVERWORLD, Integer.MAX_VALUE, Integer.MIN_VALUE, 256);
        assertEquals(LandingArea.WORLD_EDGE - 256, edge.centerX());
        assertEquals(-(LandingArea.WORLD_EDGE - 256), edge.centerZ());
        assertEquals(LandingArea.WORLD_EDGE, edge.maxX());
        assertEquals(-LandingArea.WORLD_EDGE, edge.minZ());

        LandingArea near = LandingArea.around(Level.OVERWORLD, 29_999_000, 0, 2000);
        assertEquals(LandingArea.WORLD_EDGE - 2000, near.centerX(), "moved in along x only");
        assertEquals(0, near.centerZ());

        assertEquals(new LandingArea(Level.OVERWORLD, 1000, -2000, 256), LandingArea.around(Level.OVERWORLD, 1000, -2000, 256),
                "an anchor well inside the world is not moved");
    }
}
