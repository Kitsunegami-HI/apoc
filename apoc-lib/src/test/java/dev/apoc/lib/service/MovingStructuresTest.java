package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class MovingStructuresTest {
    @Test
    void withoutAProviderThereAreNone() {
        assertTrue(MovingStructures.ABSENT.standing(null).isEmpty());
        assertTrue(MovingStructures.ABSENT.at(null, BlockPos.ZERO).isEmpty());
    }

    @Test
    void aPlaceIsInTheOneWhoseBoxItIsIn() {
        MovingStructures.Standing shop = new MovingStructures.Standing(ApocLib.id("shop"), new BoundingBox(0, 60, 0, 3, 64, 6), "a");
        MovingStructures.Standing nest = new MovingStructures.Standing(ApocLib.id("nest"), new BoundingBox(100, 50, 100, 120, 70, 120), "a");
        MovingStructures two = level -> List.of(shop, nest);
        assertEquals(Optional.of(shop), two.at(null, new BlockPos(3, 64, 6)), "its last block is in it");
        assertEquals(Optional.of(nest), two.at(null, new BlockPos(100, 50, 120)));
        assertTrue(two.at(null, new BlockPos(4, 64, 6)).isEmpty(), "a block past it is not");
        assertTrue(two.at(null, new BlockPos(110, 71, 110)).isEmpty(), "nor one over it");
    }
}
