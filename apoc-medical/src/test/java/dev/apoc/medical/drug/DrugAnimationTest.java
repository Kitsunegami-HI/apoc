package dev.apoc.medical.drug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

/** The {@code animation} field of drug data: its values, and {@code bandage}, the old name of {@code wrap} (#132). */
class DrugAnimationTest {
    private static Drug.Animation read(String name) {
        return Drug.Animation.CODEC.parse(JsonOps.INSTANCE, new JsonPrimitive(name)).getOrThrow();
    }

    @Test
    void everyValueReadsAsWritten() {
        for (Drug.Animation a : Drug.Animation.values()) {
            assertEquals(a, read(a.getSerializedName()));
            assertEquals(new JsonPrimitive(a.getSerializedName()), Drug.Animation.CODEC.encodeStart(JsonOps.INSTANCE, a).getOrThrow());
        }
    }

    @Test
    void bandageReadsAsWrap() {
        assertEquals(Drug.Animation.WRAP, read("bandage"));
    }

    @Test
    void anythingElseIsAnError() {
        assertTrue(Drug.Animation.CODEC.parse(JsonOps.INSTANCE, new JsonPrimitive("dance")).isError());
    }
}
