package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.fx.client.Malaise;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodyState;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SickSightTest {
    @Test
    void symptomsAreSeen() {
        assertEquals(Malaise.NONE, sight(Map.of(Symptom.COUGH, 2, Symptom.WEAKNESS, 1)));
        assertEquals(new Malaise(1, 0, 0.5f, 0, 0), sight(Map.of(Symptom.DIZZINESS, 1, Symptom.FEVER, 1)));
        assertEquals(new Malaise(1, 1, 1, 0.5f, 0), sight(Map.of(Symptom.DIZZINESS, 2, Symptom.FEVER, 2, Symptom.LIGHTS, 1)));
        assertEquals(new Malaise(0, 0, 0, 0, 1), sight(Map.of(Symptom.COLORLESS, 1)));
    }

    private static Malaise sight(Map<Symptom, Integer> felt) {
        return SickSight.of(new BodyState.Symptoms(felt, 0));
    }
}
