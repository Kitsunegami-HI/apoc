package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class MedicalApiTest {
    @Test
    void withoutAProviderNobodyIsOutCold() {
        assertFalse(MedicalApi.ABSENT.isOut(null));
        assertFalse(MedicalApi.ABSENT.isDowned(null));
    }

    /** lib 1.26.0: without apoc-medical a non-player treats no one, itself or another. */
    @Test
    void withoutAProviderNoOneIsTreated() {
        assertNull(MedicalApi.ABSENT.plan(null, null, null));
        assertFalse(MedicalApi.ABSENT.use(null, null, null));
    }

    @Test
    void withoutAProviderNobodyIsHeldAndReleasingDoesNothing() {
        assertFalse(MedicalApi.ABSENT.isHeld(null));
        assertDoesNotThrow(() -> MedicalApi.ABSENT.release(null));
    }

    /** lib 1.29.0: without apoc-medical a non-player brings no one held round with a kit. */
    @Test
    void withoutAProviderNoOneHeldIsRescued() {
        assertNull(MedicalApi.ABSENT.planRescue(null, null, null));
        assertFalse(MedicalApi.ABSENT.rescue(null, null, null));
    }

    /** lib 1.31.0: without apoc-medical nobody lies on a surgery bed, and extracting changes nothing. */
    @Test
    void withoutAProviderNobodyIsOnABedAndExtractingDoesNothing() {
        assertFalse(MedicalApi.ABSENT.onSurgeryBed(null));
        assertDoesNotThrow(() -> MedicalApi.ABSENT.extracted(null));
    }
}
