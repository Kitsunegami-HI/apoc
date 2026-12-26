package dev.apoc.mobs.horde;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.mobs.horde.HordeMix.Entry;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class HordeMixTest {
    private static final ResourceLocation A = ResourceLocation.parse("apoc_mobs:a"), B = ResourceLocation.parse("apoc_mobs:b"), OTHER = ResourceLocation.parse("other:c");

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
}
