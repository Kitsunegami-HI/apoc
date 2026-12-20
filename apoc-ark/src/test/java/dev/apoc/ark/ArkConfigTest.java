package dev.apoc.ark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class ArkConfigTest {
    @Test
    void readsAnchors() {
        assertEquals(Optional.of(Optional.empty()), ArkConfig.parseAnchor(""), "blank is the world spawn");
        assertEquals(Optional.of(Optional.empty()), ArkConfig.parseAnchor("   "));
        assertEquals(Optional.of(Optional.of(new ColumnPos(100, -20))), ArkConfig.parseAnchor("100 -20"));
        assertEquals(Optional.of(Optional.of(new ColumnPos(-3, 12))), ArkConfig.parseAnchor("  -3   12 "));
        assertTrue(ArkConfig.parseAnchor("1").isEmpty());
        assertTrue(ArkConfig.parseAnchor("1 2 3").isEmpty());
        assertTrue(ArkConfig.parseAnchor("1.5 2").isEmpty());
    }

    /** What a server gets with no config file yet: the hull in apoc_ark:ark, the grass in its middle free to build on. */
    @Test
    void defaultsPutTheHullInTheArk() {
        ArkConfig.Rules rules = ArkConfig.defaultRules();
        ArkConfig.Ship ship = ArkConfig.defaultShip();
        ResourceKey<Level> ark = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apoc_ark:ark"));
        assertEquals(ark, ship.dimension());
        assertEquals(ArkConfig.Ship.DEFAULT, ship);
        assertTrue(ship.anchor().isEmpty(), "the default anchor is not the world spawn");
        assertEquals(256, ship.landingRadius());
        assertTrue(rules.isArk(ark));
        assertTrue(rules.inFreeBuildZone(ark, ship.hullCenter().above()), "the middle of the default hull is not a free-build zone");
        assertTrue(rules.inFreeBuildZone(ark, ship.hullCenter().offset(20, 1, 0)), "the free-build zone is smaller than the hull's grass");
        assertFalse(rules.inFreeBuildZone(ark, ship.hullCenter().offset(21, 1, 0)), "the free-build zone reaches the hull");
        assertTrue(rules.protectBlocks());
        assertFalse(rules.permitOnlyTravel());
    }

    /** The stall is apoc-trade's 千両屋, 128 blocks at least from the anchor and from safehouses (the lead, 2026-12-18). */
    @Test
    void theStallIsSenryouYa() {
        assertEquals(ArkConfig.Stall.DEFAULT, ArkConfig.defaultStall());
        assertEquals(ResourceLocation.parse("apoc_trade:senryou_ya"), ArkConfig.defaultStall().template().orElseThrow());
        assertEquals(128, ArkConfig.defaultStall().distance());
    }

    /** The sniper nest uses apoc-ark's camp/sniper_nest template by default, 128 blocks at least from the anchor and safehouses. */
    @Test
    void theSniperNestIsInCamp() {
        assertEquals(ArkConfig.SniperNest.DEFAULT, ArkConfig.defaultSniperNest());
        assertEquals(ResourceLocation.parse("apoc_ark:camp/sniper_nest"), ArkConfig.defaultSniperNest().template().orElseThrow());
        assertEquals(128, ArkConfig.defaultSniperNest().distance());
    }

    /** On its own apoc-ark leaves players where vanilla puts them; the pack turns these on. It pre-generates by default. */
    @Test
    void comingAboardIsThePacksAndPregenIsOn() {
        assertEquals(ArkConfig.Aboard.DEFAULT, ArkConfig.defaultAboard());
        assertFalse(ArkConfig.defaultAboard().respawnAboard());
        assertFalse(ArkConfig.defaultAboard().startAboard());
        assertEquals(ArkConfig.Pregen.DEFAULT, ArkConfig.defaultPregen());
        assertTrue(ArkConfig.defaultPregen().chunksPerTick() > 0);
    }

    /** Three minutes' warning, 2.5 minutes a region (512 blocks), a minute and a half at least, a circle of 128 to hold on. */
    @Test
    void voyagesGoAtTheDesignsPace() {
        assertEquals(ArkConfig.Voyage.DEFAULT, ArkConfig.defaultVoyage());
        assertEquals(180 * 20, ArkConfig.defaultVoyage().departTicks());
        assertEquals(150, 512 / ArkConfig.defaultVoyage().speed(), 1);
        assertEquals(90 * 20, ArkConfig.defaultVoyage().minFlightTicks());
        assertEquals(128, ArkConfig.defaultVoyage().holdRadius());
    }

    /** A minute to vote, ten minutes' stay after mooring, four fuel a region, seven by seven regions on the chart. */
    @Test
    void votesAndFuelGoAtTheDesignsPace() {
        assertEquals(ArkConfig.Chart.DEFAULT, ArkConfig.defaultChart());
        assertEquals(60 * 20, ArkConfig.defaultChart().voteTicks());
        assertEquals(10 * 60 * 20, ArkConfig.defaultChart().minStayTicks());
        assertEquals(4, ArkConfig.defaultChart().fuelPerRegion());
        assertEquals(3, ArkConfig.defaultChart().radius());
    }

    @Test
    void theHullAndCabinDimensionsAreAlwaysTheArk() {
        ResourceKey<Level> hull = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apoc_ark:ark"));
        ResourceKey<Level> cabins = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apoc_ark:cabins"));
        assertEquals(Set.of(hull, cabins), ArkConfig.arkDimensions(List.of(), hull, cabins));
        assertEquals(Set.of(hull, cabins, Level.END), ArkConfig.arkDimensions(List.of("minecraft:the_end"), hull, cabins));
        assertEquals(Set.of(hull, cabins), ArkConfig.arkDimensions(List.of("apoc_ark:ark"), hull, cabins));
    }

    /** The cabins are in apoc_ark:cabins, an ark dimension; T1 is free, T2 costs 1500, T3 4500; a day's catching up. */
    @Test
    void cabinsAreAnArkDimensionAndCostMoney() {
        ArkConfig.Cabins cabins = ArkConfig.defaultCabins();
        assertEquals(ArkConfig.Cabins.DEFAULT, cabins);
        assertEquals(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apoc_ark:cabins")), cabins.dimension());
        assertTrue(ArkConfig.defaultRules().isArk(cabins.dimension()), "the cabins are not one of the ark's dimensions");
        assertEquals(0, cabins.price(1));
        assertEquals(1500, cabins.price(2));
        assertEquals(4500, cabins.price(3));
        assertEquals(13500, cabins.price(4));
        assertEquals(40500, cabins.price(5));
        assertEquals(24000, cabins.catchUpTicks());
    }

    @Test
    void readsBlockPositions() {
        assertEquals(Optional.of(new BlockPos(0, 200, -7)), ArkConfig.parseBlockPos("0 200 -7"));
        assertTrue(ArkConfig.parseBlockPos("0 200").isEmpty());
        assertTrue(ArkConfig.parseBlockPos("a b c").isEmpty());
    }
}
