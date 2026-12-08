package dev.apoc.raid.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.attach.SpawnOrigin.Kind;
import dev.apoc.raid.ApocRaid;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MobSpawnType;
import org.junit.jupiter.api.Test;

class SpawnGateTest {
    @Test
    void everyVanillaSpawnTypeHasAnOrigin() {
        for (MobSpawnType type : MobSpawnType.values()) {
            assertNotEquals(Kind.UNKNOWN, SpawnGate.kindOf(type), type.name());
        }
    }

    @Test
    void vanillaOwnSpawningIsNatural() {
        assertEquals(Kind.NATURAL, SpawnGate.kindOf(MobSpawnType.PATROL));
        assertEquals(Kind.NATURAL, SpawnGate.kindOf(MobSpawnType.EVENT));
        assertEquals(Kind.SPAWNER, SpawnGate.kindOf(MobSpawnType.TRIAL_SPAWNER));
        assertEquals(Kind.COMMAND, SpawnGate.kindOf(MobSpawnType.SPAWN_EGG));
    }

    @Test
    void countsAreKeptByOriginAndMod() {
        GateCounts counts = new GateCounts();
        counts.add(Kind.SUMMONED, "born_in_chaos_v1");
        counts.add(Kind.SUMMONED, "born_in_chaos_v1");
        counts.add(Kind.NATURAL, "minecraft");
        assertEquals(2, counts.get(Kind.SUMMONED, "born_in_chaos_v1"));
        assertEquals(0, counts.get(Kind.NATURAL, "born_in_chaos_v1"));
        assertEquals(Map.of("natural/minecraft", 1L, "summoned/born_in_chaos_v1", 2L), counts.snapshot());
        counts.clear();
        assertEquals(0, counts.get(Kind.NATURAL, "minecraft"));
    }

    @Test
    void onlyTheGatesOwnMarksCountAsItsOwn() {
        assertTrue(SpawnGate.markedByGate(SpawnOrigin.of(Kind.NATURAL, ApocRaid.id("gate/natural"))));
        assertFalse(SpawnGate.markedByGate(SpawnOrigin.of(Kind.DIRECTOR, ApocRaid.id("director"))));
        assertFalse(SpawnGate.markedByGate(SpawnOrigin.of(Kind.PLAYER, ResourceLocation.fromNamespaceAndPath("logos", "gate/summon"))));
        assertFalse(SpawnGate.markedByGate(SpawnOrigin.UNKNOWN));
    }
}
