package dev.apoc.raid.loot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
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
    void disastersOnThere() {
        ResourceLocation ash = ResourceLocation.fromNamespaceAndPath("apoc_raid", "ash_storm");
        ResourceLocation cold = ResourceLocation.fromNamespaceAndPath("apoc_raid", "cold_snap");
        RegionLootCondition storm = parse("{\"disasters\": [\"apoc_raid:ash_storm\"], \"min_disaster_intensity\": 0.5}");
        assertEquals(List.of(ash), storm.disasters());
        assertTrue(storm.matchesDisasters(List.of(new RegionQuery.ActiveDisaster(ash, DisasterEvent.Phase.ACTIVE, 0.5f))));
        assertFalse(storm.matchesDisasters(List.of(new RegionQuery.ActiveDisaster(ash, DisasterEvent.Phase.ACTIVE, 0.49f))), "too weak there");
        assertFalse(storm.matchesDisasters(List.of(new RegionQuery.ActiveDisaster(cold, DisasterEvent.Phase.ACTIVE, 1))), "another disaster");
        assertFalse(storm.matchesDisasters(List.of()), "none on");
        RegionLootCondition anyStrength = parse("{\"disasters\": [\"apoc_raid:ash_storm\"]}");
        assertFalse(anyStrength.matchesDisasters(List.of(new RegionQuery.ActiveDisaster(ash, DisasterEvent.Phase.WARNING, 0))),
                "a warning is not the disaster yet");
        assertTrue(parse("{}").matchesDisasters(List.of()), "no disasters asked for");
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
