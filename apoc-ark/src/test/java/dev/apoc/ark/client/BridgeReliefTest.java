package dev.apoc.ark.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.map.ShardPos;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class BridgeReliefTest {
    @Test
    void northUpGridCoversExactlyTheMooringEvenAtTheWorldEdge() {
        for (int radius : new int[] {32, 115, 256, ArkConfig.MAX_LANDING_RADIUS}) {
            for (int center : new int[] {-LandingArea.WORLD_EDGE, -513, -1, 0, 511, LandingArea.WORLD_EDGE}) {
                LandingArea area = LandingArea.around(Level.OVERWORLD, center, -center, radius);
                Set<ShardPos> asked = new HashSet<>();
                BridgeRelief map = new BridgeRelief(area, (pos, lod) -> {
                    assertTrue(asked.add(pos), "duplicate tile request");
                    return null;
                });
                int last = BridgeRelief.SIDE - 1;
                assertEquals(area.centerX(), map.coordinate(area.minX(), last / 2));
                assertEquals(area.centerZ(), map.coordinate(area.minZ(), last / 2));
                assertEquals(area.minX(), map.coordinate(area.minX(), 0));
                assertEquals(area.maxZ(), map.coordinate(area.minZ(), last));
                Set<ShardPos> expected = new HashSet<>();
                for (int x = 0; x <= last; x++) {
                    int wx = map.coordinate(area.minX(), x);
                    if (x > 0) assertTrue(wx > map.coordinate(area.minX(), x - 1));
                    for (int z = 0; z <= last; z++) {
                        int wz = map.coordinate(area.minZ(), z);
                        assertTrue(area.contains(wx, wz));
                        expected.add(ShardPos.ofBlock(wx, wz));
                    }
                }
                map.refresh(0);
                map.refresh(0);
                assertEquals(expected, asked);
                assertEquals(0, map.known);
                for (float h : map.height) assertTrue(Float.isNaN(h));
            }
        }
    }
}
