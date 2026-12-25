package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.apoc.lib.region.RegionPos;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class ArkQueryTest {
    /** An ark from before lib 1.3.0: it knows only {@code arkRegion}. */
    private record OldArk(Optional<RegionPos> region) implements ArkQuery {
        @Override
        public Optional<RegionPos> arkRegion(MinecraftServer server) {
            return region;
        }

        @Override
        public Optional<GlobalPos> anchorage(MinecraftServer server) {
            return Optional.empty();
        }

        @Override
        public Optional<GlobalPos> returnPoint(ServerPlayer player, Return reason) {
            return Optional.empty();
        }

        @Override
        public boolean moduleAvailable(MinecraftServer server, ResourceLocation module) {
            return false;
        }
    }

    @Test
    void withoutAnArkThereAreNoArkRegions() {
        assertEquals(Set.of(), ArkQuery.ABSENT.arkRegions(null));
    }

    @Test
    void anArkFromBeforeLib1_27HasNoReturnPointForAnyoneButAPlayer() {
        assertEquals(Optional.empty(), new OldArk(Optional.empty()).returnPoint((MinecraftServer) null, ArkQuery.Return.CASUALTY));
        assertEquals(Optional.empty(), ArkQuery.ABSENT.returnPoint((MinecraftServer) null, ArkQuery.Return.EXTRACTED));
    }

    /** lib 1.30.0: without an ark, or with one from before, nowhere is aboard. */
    @Test
    void withoutAnArkNowhereIsAboard() {
        assertFalse(ArkQuery.ABSENT.aboard(null));
        assertFalse(new OldArk(Optional.empty()).aboard(null));
    }

    @Test
    void anArkThatKnowsOnlyItsRegionHasThatOne() {
        assertEquals(Set.of(new RegionPos(-1, 2)), new OldArk(Optional.of(new RegionPos(-1, 2))).arkRegions(null));
        assertEquals(Set.of(), new OldArk(Optional.empty()).arkRegions(null));
    }

    /** lib 1.53.0: an ark from before has all of its regions for a landing area; without one there is none. */
    @Test
    void anArkFromBeforeLib1_53LandsAnywhereInItsRegions() {
        assertEquals(Optional.empty(), ArkQuery.ABSENT.landingArea(null));
        BoundingBox area = new OldArk(Optional.of(new RegionPos(-1, 2))).landingArea(null).orElseThrow();
        int side = RegionPos.sizeBlocks();
        assertEquals(new BoundingBox(-side, DimensionType.MIN_Y, 2 * side, -1, DimensionType.MAX_Y, 3 * side - 1), area);
    }
}
