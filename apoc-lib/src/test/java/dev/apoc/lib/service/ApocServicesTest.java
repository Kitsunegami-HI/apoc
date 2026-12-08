package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class ApocServicesTest {
    interface Greeter {
        String greet();
    }

    private static final Greeter ABSENT = () -> "nobody";
    private static final ServiceKey<Greeter> PROVIDED = new ServiceKey<>(ResourceLocation.fromNamespaceAndPath("test", "provided"), Greeter.class, ABSENT);
    private static final ServiceKey<Greeter> MISSING = new ServiceKey<>(ResourceLocation.fromNamespaceAndPath("test", "missing"), Greeter.class, ABSENT);

    /** One test: the registry is static, and the first get closes it for the rest of the run. */
    @Test
    void providersComeFirstThenTheListCloses() {
        Greeter impl = () -> "hello";
        ApocServices.provide(PROVIDED, impl, "first");
        assertThrows(IllegalStateException.class, () -> ApocServices.provide(PROVIDED, () -> "again", "second"),
                "a second provider of the same service should be refused");

        assertSame(impl, ApocServices.get(PROVIDED));
        assertTrue(ApocServices.present(PROVIDED));
        assertSame(ABSENT, ApocServices.get(MISSING), "an unprovided service answers with its absent implementation");
        assertFalse(ApocServices.present(MISSING));

        assertThrows(IllegalStateException.class, () -> ApocServices.provide(MISSING, () -> "late", "late"),
                "a provider after the first get should be refused");
        assertSame(ABSENT, ApocServices.get(MISSING), "a refused late provider must not take effect");
    }
}
