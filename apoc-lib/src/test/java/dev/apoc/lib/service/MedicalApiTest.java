package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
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

    /** lib 1.30.0: without apoc-medical nobody has wounds a paid treatment mends, and treating mends nothing. */
    @Test
    void withoutAProviderThereIsNothingToTreat() {
        assertTrue(MedicalApi.ABSENT.treatment(null).isEmpty());
        assertFalse(MedicalApi.ABSENT.treat(null));
    }

    /** lib 1.33.0: without apoc-medical nobody is to be brought round by a paid treatment, and bringing round does nothing. */
    @Test
    void withoutAProviderNobodyIsBroughtRound() {
        assertTrue(MedicalApi.ABSENT.bringingRound(null).isEmpty());
        assertFalse(MedicalApi.ABSENT.bringRound(null));
    }

    /** lib 1.30.0: a treatment's lines are its own, whatever happens to the list it was made from. */
    @Test
    void aTreatmentKeepsItsLines() {
        List<Component> lines = new ArrayList<>(List.of(Component.literal("left leg")));
        MedicalApi.Treatment treatment = new MedicalApi.Treatment(3, 1, 0, false, lines);
        lines.clear();
        assertEquals(1, treatment.lines().size());
        assertThrows(UnsupportedOperationException.class, () -> treatment.lines().add(Component.literal("more")));
    }

    /** lib 1.36.0: a treatment made as before counts no part short of its max health; one that says so keeps it. */
    @Test
    void aTreatmentCountsPartsThatLostMaxHealth() {
        assertEquals(0, new MedicalApi.Treatment(3, 1, 0, false, List.of()).reduced());
        assertEquals(2, new MedicalApi.Treatment(3, 1, 0, false, List.of(), 2).reduced());
    }

    /** lib 1.36.0: without apoc-medical nobody tends anyone, nobody is tended, and nothing stops bleeding. */
    @Test
    void withoutAProviderNobodyIsTended() {
        assertFalse(MedicalApi.ABSENT.tend(null, null));
        assertFalse(MedicalApi.ABSENT.tended(null));
        assertFalse(MedicalApi.ABSENT.stopsBleeding(null, null, null));
    }

    /** lib 1.31.0: without apoc-medical nobody lies on a surgery bed, and extracting changes nothing. */
    @Test
    void withoutAProviderNobodyIsOnABedAndExtractingDoesNothing() {
        assertFalse(MedicalApi.ABSENT.onSurgeryBed(null));
        assertDoesNotThrow(() -> MedicalApi.ABSENT.extracted(null));
    }

    /** lib 1.32.0: without apoc-medical there are no surgery beds, and nobody lies down on one. */
    @Test
    void withoutAProviderThereIsNoSurgeryBedToLieOn() {
        assertNull(MedicalApi.ABSENT.surgeryBed(null, null));
        assertFalse(MedicalApi.ABSENT.lieOnSurgeryBed(null, null));
    }
}
