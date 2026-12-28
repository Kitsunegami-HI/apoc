package dev.apoc.mobs.horde;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.mobs.horde.HordeMix.Entry;
import dev.apoc.mobs.kind.Waters;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class HordeMixTest {
    private static final ResourceLocation A = ResourceLocation.parse("apoc_mobs:a"), B = ResourceLocation.parse("apoc_mobs:b"), OTHER = ResourceLocation.parse("other:c");
    private static final ResourceLocation C = ResourceLocation.parse("apoc_mobs:c"), ANOTHER = ResourceLocation.parse("other:d");

    private static Map<ResourceLocation, Integer> whole(HordeMix mix, int size, float threat, boolean otherThere) {
        RandomSource random = RandomSource.create(7);
        Map<ResourceLocation, Integer> came = new HashMap<>();
        for (int i = 0; i < size; i++) {
            ResourceLocation next = mix.draw(false, threat, size, t -> came.getOrDefault(t, 0), t -> otherThere || !t.equals(OTHER), random);
            if (next != null) came.merge(next, 1, Integer::sum);
        }
        return came;
    }

    /** From its threat level on, and never more than {@code most}. */
    @Test
    void theyComeFromTheirThreatOnAndNoMoreThanSoMany() {
        HordeMix mix = new HordeMix(List.of(new Entry(A, 1, 0, 0), new Entry(B, 50, 30, 2)), List.of(), 0.15F);
        assertEquals(Map.of(A, 40), whole(mix, 40, 29, true));
        assertEquals(Map.of(A, 38, B, 2), whole(mix, 40, 30, true));
    }

    /** Other mods' are 15% of it at most, and those not installed do not come. */
    @Test
    void othersAreFew() {
        HordeMix mix = new HordeMix(List.of(new Entry(A, 1, 0, 0), new Entry(OTHER, 100, 0, 0)), List.of(), 0.15F);
        assertEquals(Map.of(A, 34, OTHER, 6), whole(mix, 40, 0, true));
        assertEquals(Map.of(A, 40), whole(mix, 40, 0, false));
        assertEquals(Map.of(A, 6), whole(mix, 6, 0, true));
    }

    @Test
    void withNothingThatMayNoneComes() {
        assertNull(new HordeMix(List.of(new Entry(A, 1, 50, 0)), List.of(), 0).draw(false, 10, 5, t -> 0, t -> true, RandomSource.create(1)));
        assertNull(new HordeMix(List.of(new Entry(A, 1, 0, 0)), List.of(), 0).draw(true, 10, 5, t -> 0, t -> true, RandomSource.create(1)));
    }

    /** Out of the water only what is said to come out of it does, by the same rules, and of that only what fits where it would. */
    @Test
    void outOfTheWaterComesWhatIsOfIt() {
        HordeMix mix = new HordeMix(List.of(new Entry(A, 1, 0, 0)), List.of(new Entry(B, 1, 0, 0), new Entry(C, 1000, 45, 1)), List.of(new Entry(A, 1, 0, 0)), 0.15F);
        assertEquals(Map.of(B, 40), fromWater(mix, 40, 44, e -> true));
        assertEquals(Map.of(B, 39, C, 1), fromWater(mix, 40, 45, e -> true));
        assertEquals(Map.of(B, 40), fromWater(mix, 40, 45, e -> !e.entity().equals(C)));
        assertEquals(Map.of(A, 40), whole(mix, 40, 45, true));
        assertTrue(mix.hasForWater(0, 40, t -> 0, t -> true));
        HordeMix dry = new HordeMix(List.of(new Entry(A, 1, 0, 0)), List.of(), 0.15F);
        assertFalse(dry.hasForWater(100, 40, t -> 0, t -> true));
        assertEquals(Map.of(), fromWater(dry, 40, 100, e -> true));
    }

    /** Other mods' are 15% of the whole horde, whichever way they come. */
    @Test
    void othersOutOfTheWaterCountToo() {
        HordeMix mix = new HordeMix(List.of(new Entry(A, 1, 0, 0)), List.of(new Entry(B, 1, 0, 0), new Entry(OTHER, 100, 0, 0)), List.of(), 0.15F);
        assertEquals(Map.of(B, 34, OTHER, 6), fromWater(mix, 40, 0, e -> true));
        HordeMix both = new HordeMix(List.of(new Entry(A, 1, 0, 0), new Entry(ANOTHER, 100, 0, 0)), List.of(new Entry(B, 1, 0, 0), new Entry(OTHER, 100, 0, 0)), List.of(), 0.15F);
        assertEquals(B, both.drawFromWater(0, 40, t -> t.equals(ANOTHER) ? 6 : 0, t -> true, e -> true, RandomSource.create(1)));
    }

    private static Map<ResourceLocation, Integer> fromWater(HordeMix mix, int size, float threat, Predicate<Entry> fits) {
        RandomSource random = RandomSource.create(7);
        Map<ResourceLocation, Integer> came = new HashMap<>();
        for (int i = 0; i < size; i++) {
            ResourceLocation next = mix.drawFromWater(threat, size, t -> came.getOrDefault(t, 0), t -> true, fits, random);
            if (next != null) came.merge(next, 1, Integer::sum);
        }
        return came;
    }

    /** One elite in twenty, two at most, each by the group's difficulty. */
    @Test
    void elitesAreOneInTwenty() {
        RandomSource random = RandomSource.create(3);
        assertEquals(0, HordeMix.elites(19, 100, random));
        assertEquals(1, HordeMix.elites(20, 100, random));
        assertEquals(2, HordeMix.elites(200, 40, random));
        assertEquals(0, HordeMix.elites(200, 0, random));
        int n = 0;
        for (int i = 0; i < 4000; i++) n += HordeMix.elites(20, 10, random);
        assertEquals(1000, n, 120);
    }

    /** What ships reads, names only this mod's infected, and its elites are elites. */
    @Test
    void theUsualOneReads() throws IOException {
        try (Reader in = new FileReader(new File(System.getProperty("apoc.resources"), "data/apoc_mobs/apoc_mobs/horde/usual.json"))) {
            HordeMix mix = HordeMix.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(in)).getOrThrow();
            Stream.concat(mix.entries().stream(), mix.elites().stream()).forEach(e ->
                    assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(e.entity()), e.entity() + " is not registered"));
            assertTrue(mix.elites().stream().allMatch(e -> e.entity().getPath().endsWith("_elite")));
            assertTrue(mix.entries().stream().noneMatch(e -> e.entity().getPath().endsWith("_elite")));
            assertEquals(0.15F, mix.others());
        }
    }

    /** What of that comes out of the water: the sunken by far the most, no floater and no lurer, and haulers one at most, where their chain reaches. */
    @Test
    void theUsualOneHasTheWaters() throws IOException {
        try (Reader in = new FileReader(new File(System.getProperty("apoc.resources"), "data/apoc_mobs/apoc_mobs/horde/usual.json"))) {
            HordeMix mix = HordeMix.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(in)).getOrThrow();
            Map<String, Entry> water = mix.water().stream().collect(Collectors.toMap(e -> e.entity().toString(), e -> e));
            assertEquals(Set.of("apoc_mobs:sunken", "apoc_mobs:finned", "apoc_mobs:hauler"), water.keySet());
            assertTrue(water.get("apoc_mobs:sunken").weight() > 3 * (water.get("apoc_mobs:finned").weight() + water.get("apoc_mobs:hauler").weight()));
            assertEquals(20, water.get("apoc_mobs:finned").from());
            assertEquals(45, water.get("apoc_mobs:hauler").from());
            assertEquals(1, water.get("apoc_mobs:hauler").most());
            assertEquals(new Waters(false, 8, 13), water.get("apoc_mobs:hauler").waters());
        }
    }
}
