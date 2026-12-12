package dev.apoc.medical.drug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The {@code aftermath} entries of drug data: only kinds that do something once the curve has ended are read. */
class AftermathTest {
    private static DataResult<Drug.Aftermath> read(ResourceLocation type) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type.toString());
        json.addProperty("ticks", 100);
        return Drug.Aftermath.CODEC.parse(JsonOps.INSTANCE, json);
    }

    @Test
    void theKindsThatWorkAfterwardsAreRead() {
        for (ResourceLocation type : Drug.EffectTypes.AFTERMATH) {
            Drug.Aftermath a = read(type).getOrThrow();
            assertEquals(type, a.type());
            assertEquals(100, a.ticks());
        }
    }

    @Test
    void theRestAreRefused() {
        for (ResourceLocation type : Drug.EffectTypes.ALL) {
            if (Drug.EffectTypes.AFTERMATH.contains(type)) continue;
            assertTrue(read(type).isError(), type + " was read as an aftermath");
        }
        assertTrue(read(ResourceLocation.fromNamespaceAndPath("apoc_medical", "nonsense")).isError());
    }
}
