package dev.apoc.raid.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class DirectorRolesTest {
    private static final DirectorRoles R = DirectorRoles.DEFAULT;

    private static SpawnPool.Entry entry(String id, SpawnPool.Role role) {
        return SpawnPool.Entry.of(ResourceLocation.withDefaultNamespace(id), 1).withRole(role);
    }

    private static Map<SpawnPool.Role, Integer> draw(List<SpawnPool.Entry> entries, SurgePhase surge, int times) {
        RandomSource random = RandomSource.create(42);
        Map<SpawnPool.Role, Integer> counts = new EnumMap<>(SpawnPool.Role.class);
        for (int i = 0; i < times; i++) R.pick(entries, surge, random).ifPresent(e -> counts.merge(e.role(), 1, Integer::sum));
        return counts;
    }

    @Test
    void rolesComeByTheirShares() {
        List<SpawnPool.Entry> all = List.of(entry("zombie", SpawnPool.Role.MAIN), entry("husk", SpawnPool.Role.MAIN),
                entry("pillager", SpawnPool.Role.MIXED_IN), entry("ravager", SpawnPool.Role.ELITE), entry("warden", SpawnPool.Role.BOSS),
                entry("bat", SpawnPool.Role.AMBIENT), entry("vindicator", SpawnPool.Role.SCAVENGER));
        int n = 40_000;
        Map<SpawnPool.Role, Integer> got = draw(all, SurgePhase.CALM, n);
        assertEquals(0.75, got.get(SpawnPool.Role.MAIN) / (double) n, 0.015);
        assertEquals(0.15, got.get(SpawnPool.Role.MIXED_IN) / (double) n, 0.01);
        assertEquals(0.03, got.get(SpawnPool.Role.ELITE) / (double) n, 0.005);
        assertEquals(0.04, got.get(SpawnPool.Role.AMBIENT) / (double) n, 0.005);
        assertFalse(got.containsKey(SpawnPool.Role.BOSS), "a boss came with a share of 0");
    }

    @Test
    void missingRolesLeaveTheirShareToTheOthers() {
        List<SpawnPool.Entry> two = List.of(entry("zombie", SpawnPool.Role.MAIN), entry("ravager", SpawnPool.Role.ELITE));
        int n = 40_000;
        Map<SpawnPool.Role, Integer> got = draw(two, SurgePhase.CALM, n);
        assertEquals(0.03 / 0.78, got.get(SpawnPool.Role.ELITE) / (double) n, 0.006);
        // Only main entries (the standalone default pool): every draw is main.
        assertEquals(n, draw(List.of(entry("zombie", SpawnPool.Role.MAIN)), SurgePhase.CALM, n).get(SpawnPool.Role.MAIN));
        // Only roles with no share: nothing.
        assertTrue(R.pick(List.of(entry("warden", SpawnPool.Role.BOSS)), SurgePhase.CALM, RandomSource.create(1)).isEmpty());
        assertTrue(R.pick(List.of(), SurgePhase.CALM, RandomSource.create(1)).isEmpty());
    }

    @Test
    void elitesComeMoreOftenInTheWaves() {
        List<SpawnPool.Entry> two = List.of(entry("zombie", SpawnPool.Role.MAIN), entry("ravager", SpawnPool.Role.ELITE));
        int n = 40_000;
        double calm = draw(two, SurgePhase.CALM, n).get(SpawnPool.Role.ELITE) / (double) n;
        double wave = draw(two, SurgePhase.WAVE, n).get(SpawnPool.Role.ELITE) / (double) n;
        assertEquals(0.06 / 0.81, wave, 0.006);
        assertTrue(wave > calm * 1.8, "calm " + calm + ", wave " + wave);
        assertEquals(2, R.capPerRegion(SpawnPool.Role.ELITE));
        assertEquals(1, R.capPerRegion(SpawnPool.Role.BOSS));
        assertEquals(Integer.MAX_VALUE, R.capPerRegion(SpawnPool.Role.MAIN));
    }

    @Test
    void entriesReadTheirSurgePlaceAndSound() {
        SpawnPool pool = SpawnPool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"entries": [
                  {"entity": "minecraft:ravager", "role": "elite", "surge": ["wave", "ebb"], "indoor": "outdoors",
                   "sound": "minecraft:entity.ravager.roar"},
                  {"entity": "minecraft:zombie"}
                ]}""")).getOrThrow();
        SpawnPool.Entry elite = pool.entries().get(0);
        assertEquals(List.of(SurgePhase.WAVE, SurgePhase.EBB), elite.surge());
        assertEquals(SpawnPool.Indoor.OUTDOORS, elite.indoor());
        assertEquals(Optional.of(ResourceLocation.withDefaultNamespace("entity.ravager.roar")), elite.sound());
        SpawnPool.Entry plain = pool.entries().get(1);
        assertTrue(plain.surge().isEmpty() && plain.indoor() == SpawnPool.Indoor.ANY && plain.sound().isEmpty());

        RegionQuery.Info calm = RegionQuery.Info.NEUTRAL;
        RegionQuery.Info wave = new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.WAVE, false, 0);
        assertFalse(elite.matches(true, calm));
        assertTrue(elite.matches(true, wave));
        assertTrue(plain.matches(true, calm) && plain.matches(true, wave));
        assertTrue(SpawnPool.Indoor.OUTDOORS.allows(false) && !SpawnPool.Indoor.OUTDOORS.allows(true));
        assertTrue(SpawnPool.Indoor.INDOORS.allows(true) && !SpawnPool.Indoor.INDOORS.allows(false));
        assertTrue(SpawnPool.Indoor.ANY.allows(true) && SpawnPool.Indoor.ANY.allows(false));
    }
}
