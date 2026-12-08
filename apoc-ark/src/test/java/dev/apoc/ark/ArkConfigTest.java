package dev.apoc.ark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.region.RegionPos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class ArkConfigTest {
    @Test
    void readsRegions() {
        assertEquals(Optional.of(new RegionPos(0, 0)), ArkConfig.parseRegion("0 0"));
        assertEquals(Optional.of(new RegionPos(-3, 12)), ArkConfig.parseRegion("  -3   12 "));
        assertTrue(ArkConfig.parseRegion("").isEmpty());
        assertTrue(ArkConfig.parseRegion("1").isEmpty());
        assertTrue(ArkConfig.parseRegion("1 2 3").isEmpty());
        assertTrue(ArkConfig.parseRegion("1.5 2").isEmpty());
    }

    /** What a server gets with no config file yet: the hull in apoc_ark:ark, the grass in its middle free to build on. */
    @Test
    void defaultsPutTheHullInTheArk() {
        ArkConfig.Rules rules = ArkConfig.defaultRules();
        ArkConfig.Ship ship = ArkConfig.defaultShip();
        ResourceKey<Level> ark = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apoc_ark:ark"));
        assertEquals(ark, ship.dimension());
        assertEquals(ArkConfig.Ship.DEFAULT, ship);
        assertTrue(rules.isArk(ark));
        assertTrue(rules.inFreeBuildZone(ark, ship.hullCenter().above()), "the middle of the default hull is not a free-build zone");
        assertTrue(rules.inFreeBuildZone(ark, ship.hullCenter().offset(20, 1, 0)), "the free-build zone is smaller than the hull's grass");
        assertFalse(rules.inFreeBuildZone(ark, ship.hullCenter().offset(21, 1, 0)), "the free-build zone reaches the hull");
        assertTrue(rules.protectBlocks());
        assertFalse(rules.permitOnlyTravel());
    }

    @Test
    void theHullDimensionIsAlwaysTheArk() {
        ResourceKey<Level> hull = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apoc_ark:ark"));
        assertEquals(Set.of(hull), ArkConfig.arkDimensions(List.of(), hull));
        assertEquals(Set.of(hull, Level.END), ArkConfig.arkDimensions(List.of("minecraft:the_end"), hull));
        assertEquals(Set.of(hull), ArkConfig.arkDimensions(List.of("apoc_ark:ark"), hull));
    }

    @Test
    void readsBlockPositions() {
        assertEquals(Optional.of(new BlockPos(0, 200, -7)), ArkConfig.parseBlockPos("0 200 -7"));
        assertTrue(ArkConfig.parseBlockPos("0 200").isEmpty());
        assertTrue(ArkConfig.parseBlockPos("a b c").isEmpty());
    }
}
