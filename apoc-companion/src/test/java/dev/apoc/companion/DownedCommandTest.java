package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.apoc.companion.squad.Squads;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A downed player may still ping and give orders, out cold he may not (the lead, 2026-12-18). apoc-medical lets a downed
 * player through on what mods list: the two actions in its server data, the command key in its client resources. Out
 * cold, medical refuses everything itself.
 */
class DownedCommandTest {
    @Test
    void theActionsAreListedForTheDowned() throws Exception {
        assertEquals(List.of(Squads.PING.toString(), Squads.ORDER.toString()),
                strings("/data/apoc_companion/apoc_medical/downed_actions/squad_command.json", "actions"));
    }

    /** The key's name, as {@code CommandKey.KEY} registers it (a client class, not loaded here). */
    @Test
    void theKeyIsListedForTheDowned() throws Exception {
        assertEquals(List.of("key.apoc_companion.command"),
                strings("/assets/apoc_companion/apoc_medical/downed_keys/squad_command.json", "keys"));
    }

    private static List<String> strings(String resource, String field) throws Exception {
        try (InputStream in = DownedCommandTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource + " is missing");
            JsonArray array = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray(field);
            List<String> out = new ArrayList<>();
            for (JsonElement e : array) out.add(e.getAsString());
            return out;
        }
    }
}
