package dev.apoc.trade.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.trade.TradeConfig;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What a treatment costs, by the config's {@code [services]}, and when the infirmary stops it. */
class TreatTest {
    /**
     * The defaults: 3 a point, 15 an injury, 100 a part at zero, 300 the lethal wound, 500 to bring one round, 100 a part
     * short of some of its max health.
     */
    private static final TradeConfig.ServiceRules RULES = TradeConfig.Rules.DEFAULT.services();

    private static MedicalApi.Treatment of(float missing, int wounds, int disabled, boolean lethal) {
        return new MedicalApi.Treatment(missing, wounds, disabled, lethal, List.of());
    }

    @Test
    void theDefaults() {
        assertEquals(3, RULES.treatPoint());
        assertEquals(15, RULES.treatWound());
        assertEquals(100, RULES.treatDisabled());
        assertEquals(300, RULES.treatLethal());
        assertEquals(500, RULES.treatRound());
        assertEquals(100, RULES.treatReduced());
    }

    @Test
    void eachThingWrongHasItsPrice() {
        assertEquals(30, Treat.price(of(10, 0, 0, false), RULES));
        assertEquals(45, Treat.price(of(0, 3, 0, false), RULES));
        assertEquals(200, Treat.price(of(0, 0, 2, false), RULES));
        assertEquals(300, Treat.price(of(0, 0, 0, true), RULES));
        assertEquals(30 + 45 + 200 + 300, Treat.price(of(10, 3, 2, true), RULES));
    }

    /** lib 1.36.0: each part short of some of its max health (surgery off a bed) costs as a part at zero does, on top. */
    @Test
    void aPartShortOfItsMaxCostsAsOneAtZero() {
        assertEquals(100, Treat.price(new MedicalApi.Treatment(0, 0, 0, false, List.of(), 1), RULES));
        assertEquals(15 + 100 + 200, Treat.price(new MedicalApi.Treatment(5, 0, 1, false, List.of(), 2), RULES));
        assertEquals(15 + 100 + 200 + 500, Treat.price(new MedicalApi.Treatment(5, 0, 1, false, List.of(), 2), true, RULES));
    }

    /** Bringing one round costs its charge on top of what is wrong with her, the sum rounded up once; not for one up. */
    @Test
    void bringingRoundCostsItsChargeOnTop() {
        assertEquals(500, Treat.price(of(0, 0, 0, false), true, RULES));
        assertEquals(32 + 15 + 100 + 300 + 500, Treat.price(of(10.5f, 1, 1, true), true, RULES));
        assertEquals(32 + 15 + 100 + 300, Treat.price(of(10.5f, 1, 1, true), false, RULES));
        assertEquals(Treat.price(of(10.5f, 1, 1, true), RULES), Treat.price(of(10.5f, 1, 1, true), false, RULES));
    }

    /** A part of a point is paid for whole, once the sum is added up; float rounding does not make it dearer. */
    @Test
    void roundedUpOnce() {
        assertEquals(2, Treat.price(of(0.5f, 0, 0, false), RULES));
        assertEquals(32, Treat.price(of(10.5f, 0, 0, false), RULES));
        assertEquals(31, Treat.price(of(10.3333333f, 0, 0, false), RULES));
        assertEquals(15, Treat.price(of(0.0000001f, 1, 0, false), RULES));
    }

    /** Other prices in the config are what is asked; all at zero, it is free. */
    @Test
    void byTheConfig() {
        TradeConfig.ServiceRules dear = new TradeConfig.ServiceRules(0.4, 0.05, 0.5, 3, 10, 60, 10, 1, 7, 1000, 2.5, 40);
        assertEquals(10 * 4 + 2 + 7 + 1000, Treat.price(of(4, 2, 1, true), dear));
        assertEquals(10 * 4 + 2 + 7 + 1000 + 3, Treat.price(of(4, 2, 1, true), true, dear));
        assertEquals(10 * 4 + 2 + 7 + 2 * 40 + 1000, Treat.price(new MedicalApi.Treatment(4, 2, 1, true, List.of(), 2), dear));
        TradeConfig.ServiceRules free = new TradeConfig.ServiceRules(0.4, 0.05, 0.5, 3, 10, 60, 0, 0, 0, 0, 0, 0);
        assertEquals(0, Treat.price(of(40, 5, 3, true), free));
        assertEquals(0, Treat.price(of(40, 5, 3, true), true, free));
        assertEquals(0, Treat.price(new MedicalApi.Treatment(40, 5, 3, true, List.of(), 4), free));
    }

    /** Only aboard the ark does an infirmary that is down stop treatment; off it (or with no ark) it is not even asked. */
    @Test
    void theInfirmary() {
        assertTrue(Treat.closed(true, () -> false).isPresent());
        assertFalse(Treat.closed(true, () -> true).isPresent());
        assertFalse(Treat.closed(false, () -> {
            throw new AssertionError("asked off the ark");
        }).isPresent());
    }
}
