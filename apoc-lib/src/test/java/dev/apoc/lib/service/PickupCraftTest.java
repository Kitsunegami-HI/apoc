package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class PickupCraftTest {
    @Test
    void withoutAProviderNobodyIsAboard() {
        assertFalse(PickupCraft.ABSENT.aboard(new PickupQuery.Pad(BlockPos.ZERO, 3), null));
    }
}
