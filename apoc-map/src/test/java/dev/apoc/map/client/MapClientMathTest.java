package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.map.TestTiles;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.Test;

class MapClientMathTest {
    @Test
    void screenAndBlocksMapBothWays() {
        MapViewport v = new MapViewport(10, 20, 200, 100);
        v.zoom(2);
        v.center(100, -50);
        assertEquals(110, v.toScreenX(100), 1e-9);
        assertEquals(70, v.toScreenY(-50), 1e-9);
        assertEquals(120, v.toScreenX(120), 1e-9);
        assertEquals(100, v.toBlockX(v.toScreenX(100)), 1e-9);
        assertEquals(-77, v.toBlockZ(v.toScreenY(-77)), 1e-9);
    }

    @Test
    void zoomKeepsThePointUnderTheMouse() {
        MapViewport v = new MapViewport(0, 0, 300, 300);
        v.center(0, 0);
        double bx = v.toBlockX(250), bz = v.toBlockZ(40);
        v.zoomAt(250, 40, 2);
        assertEquals(4, v.blocksPerPixel(), 1e-9);
        assertEquals(bx, v.toBlockX(250), 1e-9);
        assertEquals(bz, v.toBlockZ(40), 1e-9);
        v.zoomRange(0.5, 8);
        v.zoomAt(0, 0, 100);
        assertEquals(8, v.blocksPerPixel(), 1e-9);
    }

    @Test
    void panningStaysInBounds() {
        MapViewport v = new MapViewport(0, 0, 100, 100);
        v.bound(0, 0, 511, 511);
        v.center(256, 256);
        v.pan(10_000, 0);
        assertEquals(0, v.centerX(), 1e-9);
        v.pan(-10_000, -10_000);
        assertEquals(511, v.centerX(), 1e-9);
        assertEquals(511, v.centerZ(), 1e-9);
        v.fit(0, 0, 512, 512);
        assertEquals(5.12, v.blocksPerPixel(), 1e-9);
        assertEquals(256, v.centerX(), 1e-9);
    }

    @Test
    void theLevelOfDetailFollowsThePixels() {
        MapViewport v = new MapViewport(0, 0, 100, 100);
        v.zoom(1);
        assertEquals(MapViewport.FINEST_LOD, v.lod(2), "close in: the finest a map draws (4 blocks a sample)");
        v.zoom(8);
        assertEquals(1, v.lod(2), "8 blocks a GUI pixel at scale 2 is 4 a physical pixel: still 4-block samples");
        v.zoom(16);
        assertEquals(2, v.lod(2));
        v.zoom(64);
        assertEquals(5, v.lod(1), "64 blocks a pixel: 64-block samples");
        v.zoomRange(0.25, 1024);
        v.zoom(1024);
        assertEquals(TerrainTile.LEVELS - 1, v.lod(1), "no coarser than the coarsest");
    }

    @Test
    void shadingLightsTheNorthWestAndDarkensDeepWater() {
        TerrainTile flat = TestTiles.tile((x, z) -> 64, MapColor.GRASS.id, 0);
        int rgb = MapColor.GRASS.col;
        assertEquals(0xFF000000 | rgb, MapShading.argb(flat, 5, 5), "flat ground shows its own colour");
        // Ground rising to the east faces west, towards the north-west light: lit. Falling to the east: in shade.
        TerrainTile rising = TestTiles.tile((x, z) -> 64 + x, MapColor.GRASS.id, 0);
        TerrainTile falling = TestTiles.tile((x, z) -> 64 - x, MapColor.GRASS.id, 0);
        assertTrue(MapShading.light(rising, 2, 2) > 1, "a slope facing west is lit");
        assertTrue(MapShading.light(falling, 2, 2) < 1, "a slope facing east is in shade");
        TerrainTile shallow = TestTiles.tile((x, z) -> 62, MapColor.WATER.id, 1);
        TerrainTile deep = TestTiles.tile((x, z) -> 62, MapColor.WATER.id, 20);
        assertTrue((MapShading.argb(deep, 1, 1) & 0xFF) < (MapShading.argb(shallow, 1, 1) & 0xFF), "deep water is darker");
        assertEquals(0, MapShading.argb(TestTiles.unknown(new ShardPos(0, 0)), 0, 0), "unknown is transparent");
        assertEquals(0xFF332211, MapShading.abgr(0xFF112233));
        // Estimated ground: darker and greyer than surveyed, hatched, and unknown stays transparent.
        int green = 0xFF40A040, estimated = MapShading.estimated(green, 1, 1), hatched = MapShading.estimated(green, 0, 0);
        assertTrue((estimated >> 8 & 0xFF) < 0xA0 && (estimated >> 16 & 0xFF) > 0x40 * MapShading.ESTIMATE_BRIGHTNESS, "estimated green is not faded towards grey");
        assertEquals(0xFF, estimated >>> 24, "estimated ground is see-through");
        assertTrue((hatched >> 8 & 0xFF) < (estimated >> 8 & 0xFF), "the hatch line is not darker");
        assertEquals(0, MapShading.estimated(0, 3, 3), "unknown estimated ground is not transparent");
        // The texture cache holds a whole map, both layers, with room to spare: drawing it never throws out what it draws.
        assertTrue(TileTextures.MAX > 2 * TerrainMapWidget.MOST_DRAWN, "the texture cache is smaller than a map drawn whole");
        assertEquals((int) Math.ceil(Math.sqrt(TerrainMapWidget.MAX_SHARDS) / 2), TerrainMapWidget.REACH, "the reach does not follow the shards allowed");
    }
}
