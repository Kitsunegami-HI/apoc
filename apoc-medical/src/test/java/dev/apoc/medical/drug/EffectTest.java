package dev.apoc.medical.drug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.apoc.medical.ApocMedical;
import org.junit.jupiter.api.Test;

/** The effects of drug data: what each must say, and what it means by saying nothing. */
class EffectTest {
    private static DataResult<Drug.Effect> read(String fields) {
        return Drug.Effect.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{" + fields + "}"));
    }

    @Test
    void aWoundAndAnIllnessSayWhich() {
        assertTrue(read("\"type\": \"apoc_medical:wound\"").isError());
        assertTrue(read("\"type\": \"apoc_medical:catch_illness\", \"chance\": 0.5").isError());
        Drug.Effect burn = read("\"type\": \"apoc_medical:wound\", \"id\": \"apoc_medical:burn\"").getOrThrow();
        assertEquals(ApocMedical.id("burn"), burn.id().orElseThrow());
        assertEquals(1, burn.level());
        assertEquals(1, burn.chance());
    }

    @Test
    void theRestNeedNot() {
        for (var type : Drug.EffectTypes.ALL) {
            if (!Drug.EffectTypes.NAMED.contains(type)) assertTrue(read("\"type\": \"" + type + "\"").isSuccess(), type + " was refused");
        }
    }

    @Test
    void aChanceIsNoMoreThanCertain() {
        String illness = "\"type\": \"apoc_medical:catch_illness\", \"id\": \"apoc_medical:wound_infection\", \"chance\": ";
        assertEquals(0.3f, read(illness + "0.3").getOrThrow().chance());
        assertTrue(read(illness + "1.5").isError());
        assertTrue(read(illness + "-0.1").isError());
    }
}
