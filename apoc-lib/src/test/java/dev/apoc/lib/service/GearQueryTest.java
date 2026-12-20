package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class GearQueryTest {
    /** lib 1.37.0: without a provider a menu's rig and backpack slots are out of use: nothing shows, goes in or comes out. */
    @Test
    void withoutAProviderTheCarriersSlotsAreOutOfUse() {
        for (int carrier : new int[] {GearQuery.RIG, GearQuery.BACKPACK}) {
            Slot slot = GearQuery.ABSENT.carrierSlot(null, carrier, 3, 10, 20);
            assertFalse(slot.isActive());
            assertFalse(slot.mayPlace(new ItemStack(Items.APPLE)));
            assertFalse(slot.mayPickup(null));
            slot.set(new ItemStack(Items.APPLE));
            assertTrue(slot.getItem().isEmpty() && !slot.hasItem() && slot.remove(1).isEmpty());
            assertEquals(10, slot.x);
            assertEquals(20, slot.y);
        }
        assertEquals(12, GearQuery.MAX_RIG);
        assertEquals(36, GearQuery.MAX_BACKPACK);
    }
}
