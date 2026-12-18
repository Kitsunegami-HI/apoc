package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class MedicalApiTest {
    @Test
    void withoutAProviderNobodyIsOutCold() {
        assertFalse(MedicalApi.ABSENT.isOut(null));
        assertFalse(MedicalApi.ABSENT.isDowned(null));
    }

    @Test
    void withoutAProviderNobodyIsHeldAndReleasingDoesNothing() {
        assertFalse(MedicalApi.ABSENT.isHeld(null));
        assertDoesNotThrow(() -> MedicalApi.ABSENT.release(null));
    }
}
