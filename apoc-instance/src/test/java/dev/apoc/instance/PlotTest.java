package dev.apoc.instance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.instance.world.Plot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class PlotTest {
    @Test
    void biggerBuildingsTakeMoreSquares() {
        assertEquals(1, Plot.squares(1));
        assertEquals(1, Plot.squares(16));
        assertEquals(2, Plot.squares(17));
        assertEquals(2, Plot.squares(80));
        assertEquals(3, Plot.squares(81));
    }

    /** Whatever stands beside whatever: between the buildings there is the gap, and no ground is given twice. */
    @Test
    void buildingsAreFarApart() {
        int[][] sizes = {{10, 10}, {16, 16}, {30, 30}, {3, 2}, {80, 5}, {1, 40}, {16, 16}, {30, 12}};
        List<Plot> plots = new ArrayList<>();
        List<ChunkPos[]> buildings = new ArrayList<>();
        for (int round = 0; round < 12; round++) for (int[] size : sizes) {
            Plot plot = Plot.free(size[0], size[1], wanted -> plots.stream().anyMatch(wanted::overlaps));
            assertTrue(plot.x() >= 0 && plot.x() + plot.wide() <= Plot.ROW, "off the grid: " + plot);
            ChunkPos from = plot.corner(size[0], size[1]), to = new ChunkPos(from.x + size[0] - 1, from.z + size[1] - 1);
            assertTrue(plot.holds(from) && plot.holds(to), "off its ground");
            for (ChunkPos[] other : buildings) {
                int apart = Math.max(Math.max(other[0].x - to.x, from.x - other[1].x), Math.max(other[0].z - to.z, from.z - other[1].z)) - 1;
                assertTrue(apart >= Plot.GAP, "only " + apart + " chunks apart");
            }
            plots.add(plot);
            buildings.add(new ChunkPos[] {from, to});
        }
    }

    @Test
    void theFirstFreeGroundIsGivenAgain() {
        List<Plot> taken = new ArrayList<>();
        for (int i = 0; i < 3; i++) taken.add(Plot.free(10, 10, wanted -> taken.stream().anyMatch(wanted::overlaps)));
        Plot gone = taken.remove(1);
        assertEquals(gone, Plot.free(10, 10, wanted -> taken.stream().anyMatch(wanted::overlaps)));
        assertFalse(gone.overlaps(taken.get(0)) || gone.overlaps(taken.get(1)));
    }

    @Test
    void everySquareIsItsOwn() {
        Plot plot = new Plot(2, 1, 2, 3);
        assertEquals(6, plot.squares().distinct().count());
        assertTrue(plot.squares().anyMatch(s -> s == Plot.square(new ChunkPos(3 * 64 + 63, 3 * 64))));
        assertFalse(plot.holds(new ChunkPos(4 * 64, 64)));
    }
}
