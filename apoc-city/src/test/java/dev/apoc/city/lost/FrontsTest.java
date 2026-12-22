package dev.apoc.city.lost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class FrontsTest {
    private static final Set<ResourceLocation> SHOPS = Set.of(id("shop_north"), id("shop_east"), id("shop_south"), id("shop_west"));

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("apoc_city", path);
    }

    private static ResourceLocation facing(String id, Set<ResourceLocation> there, Map<Direction, Integer> roads, int first) {
        return Fronts.facing(id(id), there::contains, side -> roads.getOrDefault(side, 0), first);
    }

    @Test
    void anIdSaysWhichSideItsFrontIsOn() {
        assertEquals(Direction.NORTH, Fronts.front(id("shop/corner_north")));
        assertEquals(Direction.WEST, Fronts.front(id("shop_west")));
        assertNull(Fronts.front(id("shop")));
        assertNull(Fronts.front(id("shop_northwest_b")));
        assertNull(Fronts.front(id("shopnorth")), "only after an underscore");
    }

    @Test
    void theBrotherFacingTheRoadTakesItsPlace() {
        assertEquals(id("shop_east"), facing("shop_south", SHOPS, Map.of(Direction.EAST, 1), 0));
        assertNull(facing("shop_south", SHOPS, Map.of(Direction.SOUTH, 1), 0), "it faces one already");
        assertNull(facing("shop_south", SHOPS, Map.of(), 0), "there is no road");
        assertNull(facing("shop", SHOPS, Map.of(Direction.EAST, 1), 0), "it says nothing of its front");
    }

    @Test
    void theWidestRoadIsFacedAndOfEqualsWhicheverComesFirst() {
        assertEquals(id("shop_west"), facing("shop_south", SHOPS, Map.of(Direction.SOUTH, 1, Direction.WEST, 3, Direction.NORTH, 2), 0));
        Map<Direction, Integer> corner = Map.of(Direction.NORTH, 2, Direction.EAST, 2);
        assertEquals(id("shop_north"), facing("shop_south", SHOPS, corner, 0));
        assertEquals(id("shop_east"), facing("shop_south", SHOPS, corner, 1));
        assertNull(facing("shop_east", SHOPS, corner, 0), "it faces one as wide as any");
    }

    @Test
    void onlyBrothersThatAreThere() {
        assertNull(facing("shop_south", Set.of(id("shop_south")), Map.of(Direction.EAST, 1), 0));
        assertEquals(id("shop_north"), facing("shop_south", Set.of(id("shop_south"), id("shop_north")), Map.of(Direction.EAST, 3, Direction.NORTH, 1), 0));
    }
}
