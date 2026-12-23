package dev.apoc.raid.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class RegionProfileTest {
    private static RegionProfile parse(String json) {
        return RegionProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void onlyTheTypeIsRequired() {
        RegionProfile p = parse("{\"region_type\": \"pack:city\"}");
        assertEquals(ResourceLocation.parse("pack:city"), p.regionType());
        assertTrue(p.dimensions().isEmpty() && p.biomes().isEmpty());
        assertEquals(0, p.biomeShare());
        assertEquals(0, p.townShare());
        assertEquals(0, p.priority());
        assertEquals(0, p.tierBonus());
        assertEquals(0, p.baseMiasma());
        assertFalse(p.safeZone());
        assertTrue(p.appliesIn(Level.NETHER));
    }

    @Test
    void everyFieldReads() {
        RegionProfile p = parse("""
                {"region_type": "pack:military", "dimensions": ["minecraft:overworld"], "biomes": ["pack:military", "#pack:fortified"],
                 "biome_share": 0.35, "town_share": 0.4, "priority": 7, "tier_bonus": 2, "base_miasma": 35.5, "safe_zone": true}""");
        assertEquals(List.of(ResourceLocation.withDefaultNamespace("overworld")), p.dimensions());
        assertEquals(2, p.biomes().size());
        assertFalse(p.biomes().get(0).tag());
        assertTrue(p.biomes().get(1).tag());
        assertEquals(0.35, p.biomeShare());
        assertEquals(0.4, p.townShare());
        assertEquals(7, p.priority());
        assertEquals(35.5f, p.baseMiasma());
        assertTrue(p.safeZone());
        assertTrue(p.appliesIn(Level.OVERWORLD));
        assertFalse(p.appliesIn(Level.NETHER));
    }

    @Test
    void theBonusKeepsTiersWithinOneToFive() {
        RegionProfile up = parse("{\"region_type\": \"pack:x\", \"tier_bonus\": 3}");
        RegionProfile down = parse("{\"region_type\": \"pack:x\", \"tier_bonus\": -3}");
        assertEquals(4, up.tier(1));
        assertEquals(5, up.tier(4));
        assertEquals(1, down.tier(2));
        assertEquals(2, down.tier(5));
    }

    @Test
    void outOfRangeValuesAreRefused() {
        assertTrue(RegionProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"region_type\": \"pack:x\", \"tier_bonus\": 9}")).isError());
        assertTrue(RegionProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"region_type\": \"pack:x\", \"base_miasma\": 120}")).isError());
        assertTrue(RegionProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"region_type\": \"pack:x\", \"town_share\": 1.5}")).isError());
        assertTrue(RegionProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"region_type\": \"pack:x\", \"biome_share\": -0.1}")).isError());
        assertTrue(RegionProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"biomes\": []}")).isError());
    }
}
