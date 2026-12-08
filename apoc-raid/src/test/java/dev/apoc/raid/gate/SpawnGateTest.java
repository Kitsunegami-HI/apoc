package dev.apoc.raid.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.attach.SpawnOrigin.Kind;
import dev.apoc.raid.ApocRaid;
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
        assertEquals(ResourceLocation.fromNamespaceAndPath("apoc_raid", "spawn_gate/admitted/summoned/born_in_chaos_v1"),
                SpawnGate.admittedId(Kind.SUMMONED, "born_in_chaos_v1"));
    }

    @Test
    void onlyTheGatesOwnMarksCountAsItsOwn() {
        assertTrue(SpawnGate.markedByGate(SpawnOrigin.of(Kind.NATURAL, ApocRaid.id("gate/natural"))));
        assertFalse(SpawnGate.markedByGate(SpawnOrigin.of(Kind.DIRECTOR, ApocRaid.id("director"))));
        assertFalse(SpawnGate.markedByGate(SpawnOrigin.of(Kind.PLAYER, ResourceLocation.fromNamespaceAndPath("logos", "gate/summon"))));
        assertFalse(SpawnGate.markedByGate(SpawnOrigin.UNKNOWN));
    }
}
