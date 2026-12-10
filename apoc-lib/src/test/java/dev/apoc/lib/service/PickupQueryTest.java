package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class PickupQueryTest {
    @Test
    void withoutAProviderThereAreNoPads() {
        assertEquals(List.of(), PickupQuery.ABSENT.pads(null));
    }

    @Test
    void aPadKeepsItsPlace() {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(1, 2, 3);
        PickupQuery.Pad pad = new PickupQuery.Pad(at, 3);
        at.set(9, 9, 9);
        assertEquals(new BlockPos(1, 2, 3), pad.beacon());
    }
}
