package dev.apoc.mobs.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The senses this mod's own people have: every field is optional, so a misspelt one would go unnoticed. */
class SensesDataTest {
    private static final Path SENSES = Path.of(System.getProperty("apoc.resources"), "data/apoc_mobs/apoc_mobs/senses");

    @Test
    void everyFieldIsOneThatIsRead() throws IOException {
        int files = 0;
        try (Stream<Path> found = Files.walk(SENSES)) {
            for (Path file : found.filter(f -> f.toString().endsWith(".json")).toList()) {
                files++;
                JsonElement senses = JsonParser.parseString(Files.readString(file));
                assertEquals(List.of(), Senses.unknown(senses), file.toString());
                assertTrue(Senses.CODEC.parse(JsonOps.INSTANCE, senses).isSuccess(), file + " does not parse");
            }
        }
        assertTrue(files >= 9, "only " + files + " files");
    }

    @Test
    void whatNothingReadsIsFound() {
        assertEquals(List.of("range", "modifiers.dark"), Senses.unknown(JsonParser.parseString("""
                {"neoforge:conditions": [], "range": 128, "sight": 20, "fov": 90, "notice": [1, 0], "hearing": 1, "memory": 5,
                 "modifiers": {"dark": 1, "dark_sight": 0.5, "concealment": 1}}""")));
    }

    /** The alpha wolf sees far and is quick to notice: 128 blocks, and at 100 blocks 0.6 seconds. */
    @Test
    void theAlphaWolfSeesFar() throws IOException {
        Senses wolf = Senses.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(SENSES.resolve("alpha_wolf.json")))).getOrThrow();
        assertEquals(128, wolf.sight());
        assertEquals(0.6, wolf.noticeSeconds(100), 1e-6);
    }
}
