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

    @Test
    void painAndUnconsciousnessShowUp() {
        var parts = java.util.List.<BodyState.PartState>of();
        BodyState mild = new BodyState(parts, new BodyState.Feel(1.5f, true, false, 0, BodyState.Symptoms.NONE), BodyState.DownState.NONE);
        assertEquals(new Malaise(0.25f, 0, 0, 0, 0), SickSight.of(mild));
        assertEquals(0, SickSight.blurStrength(mild));

        BodyState mod = new BodyState(parts, new BodyState.Feel(3.5f, true, false, 0, BodyState.Symptoms.NONE), BodyState.DownState.NONE);
        assertEquals(new Malaise(0.55f, 0, 0, 0, 0), SickSight.of(mod));
        assertEquals(0.18f, SickSight.blurStrength(mod));

        BodyState severe = new BodyState(parts, new BodyState.Feel(5.5f, true, false, 0, BodyState.Symptoms.NONE), BodyState.DownState.NONE);
        assertEquals(new Malaise(0.9f, 0.65f, 0, 0, 0), SickSight.of(severe));
        assertEquals(0.38f, SickSight.blurStrength(severe));

        BodyState coma = new BodyState(parts, new BodyState.Feel(0, false, false, 0, BodyState.Symptoms.NONE),
                new BodyState.DownState(true, true, 20, 0, true, 0, false, 0));
        assertEquals(0.85f, SickSight.blurStrength(coma));
    }

    @Test
    void aSedativeHalvesPainSwayAndTheInjectionBlursSight() {
        var symptoms = new BodyState.Symptoms(Map.of(), 0, 1, 0.18f);
        var state = new BodyState(java.util.List.of(), new BodyState.Feel(1, true, false, 0, symptoms), BodyState.DownState.NONE);
        assertEquals(0.125f, SickSight.of(state).sway());
        assertEquals(0.18f, SickSight.blurStrength(state));
    }

    private static Malaise sight(Map<Symptom, Integer> felt) {
        return SickSight.of(new BodyState.Symptoms(felt, 0));
    }
}
