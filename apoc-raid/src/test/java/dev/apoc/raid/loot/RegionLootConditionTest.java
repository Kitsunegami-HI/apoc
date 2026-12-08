package dev.apoc.raid.loot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RegionLootConditionTest {
    private static RegionQuery.Info region(int tier, float miasma, float depletion, SurgePhase surge) {
        return new RegionQuery.Info(miasma, depletion, tier, Optional.empty(), surge, false, 0);
    }

    private static RegionLootCondition parse(String json) {
        return RegionLootCondition.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void emptyMatchesEverywhere() {
        RegionLootCondition any = parse("{}");
        assertEquals(new RegionLootCondition(1, 5, 0, 100, 100, List.of()), any);
        assertTrue(any.matches(RegionQuery.Info.NEUTRAL));
        assertTrue(any.matches(region(5, 100, 100, SurgePhase.WAVE)));
    }

    @Test
    void tierBounds() {
        RegionLootCondition c = parse("{\"min_tier\": 3, \"max_tier\": 4}");
        assertFalse(c.matches(region(2, 0, 0, SurgePhase.CALM)));
        assertTrue(c.matches(region(3, 0, 0, SurgePhase.CALM)));
        assertTrue(c.matches(region(4, 0, 0, SurgePhase.CALM)));
        assertFalse(c.matches(region(5, 0, 0, SurgePhase.CALM)));
    }

    @Test
    void depletionThresholdAndMiasma() {
        RegionLootCondition rare = parse("{\"max_depletion\": 60, \"min_miasma\": 20}");
        assertTrue(rare.matches(region(1, 20, 60, SurgePhase.CALM)));
        assertFalse(rare.matches(region(1, 20, 61, SurgePhase.CALM)));
        assertFalse(rare.matches(region(1, 19, 0, SurgePhase.CALM)));
    }

    @Test
    void surgePhases() {
        RegionLootCondition surge = parse("{\"surge\": [\"wave\", \"ebb\"]}");
        assertTrue(surge.matches(region(1, 0, 0, SurgePhase.WAVE)));
        assertTrue(surge.matches(region(1, 0, 0, SurgePhase.EBB)));
        assertFalse(surge.matches(region(1, 0, 0, SurgePhase.CALM)));
        assertFalse(surge.matches(region(1, 0, 0, SurgePhase.AFTERMATH)));
    }

    @Test
    void outOfRangeIsRejected() {
        assertTrue(RegionLootCondition.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("{\"min_tier\": 6}")).isError());
    }
}
