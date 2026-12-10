package dev.apoc.facility.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

final class AccessLockTest {
    private static final ResourceLocation FAC_A = ResourceLocation.fromNamespaceAndPath("apoc", "bunker_a");
    private static final ResourceLocation FAC_B = ResourceLocation.fromNamespaceAndPath("apoc", "bunker_b");
    private static final ResourceLocation CAT_MIL = ResourceLocation.fromNamespaceAndPath("apoc_facility", "military_common");
    private static final ResourceLocation CAT_LAB = ResourceLocation.fromNamespaceAndPath("apoc_facility", "lab_biochem");

    @Test
    void unlockedAcceptsAnything() {
        AccessLock lock = AccessLock.unlocked(LockMode.KEYCARD_ONLY, 8);
        assertFalse(lock.isLocked());
        assertTrue(lock.matches(false, false, AccessCredential.EMPTY));
    }

    @Test
    void keyOnlyRejectsKeycardAndMatchesFacilityOrCategory() {
        AccessLock lock = new AccessLock(Optional.of(FAC_A), List.of(CAT_MIL), LockMode.KEY_ONLY, 8, true);
        assertTrue(lock.isLocked());
        // Correct track + facility match
        assertTrue(lock.matches(true, false, AccessCredential.ofFacility(FAC_A)));
        // Correct track + category match
        assertTrue(lock.matches(true, false, AccessCredential.ofCategories(CAT_MIL)));
        // Wrong facility & wrong category
        assertFalse(lock.matches(true, false, AccessCredential.of(Optional.of(FAC_B), List.of(CAT_LAB))));
        // Right facility, wrong track (keycard instead of key)
        assertFalse(lock.matches(false, true, AccessCredential.ofFacility(FAC_A)));
    }

    @Test
    void keycardOnlyAcceptsExclusiveOrCategoryAndRejectsKey() {
        AccessLock exclusive = new AccessLock(Optional.of(FAC_A), List.of(), LockMode.KEYCARD_ONLY, 8, true);
        assertTrue(exclusive.matches(false, true, AccessCredential.ofFacility(FAC_A)));
        assertFalse(exclusive.matches(false, true, AccessCredential.ofFacility(FAC_B)));
        assertFalse(exclusive.matches(false, true, AccessCredential.ofCategories(CAT_MIL)));
        assertFalse(exclusive.matches(true, false, AccessCredential.ofFacility(FAC_A)));
    }

    @Test
    void eitherModeAcceptsBothTracks() {
        AccessLock lock = new AccessLock(Optional.empty(), List.of(CAT_MIL), LockMode.EITHER, 5, true);
        assertTrue(lock.matches(true, false, AccessCredential.ofCategories(CAT_MIL)));
        assertTrue(lock.matches(false, true, AccessCredential.ofCategories(CAT_MIL)));
        assertFalse(lock.matches(true, false, AccessCredential.ofCategories(CAT_LAB)));
    }
}
