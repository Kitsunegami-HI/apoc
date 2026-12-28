package dev.apoc.instance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.apoc.instance.world.Setting;
import java.util.List;
import org.junit.jupiter.api.Test;

class InstanceKindTest {
    private static final String LEAST = "\"name\": \"A\", \"building\": \"a:b\", \"setting\": \"open_air\", \"tier\": 3, \"gate\": \"gate\"";

    private static DataResult<InstanceKind> read(String fields) {
        return InstanceKind.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{" + fields + "}"));
    }

    private static String error(String fields) {
        return read(fields).error().orElseThrow().message();
    }

    @Test
    void whatIsLeftOutIsAsTheDocumentSays() {
        InstanceKind kind = read(LEAST).getOrThrow();
        assertEquals(Setting.OPEN_AIR, kind.setting());
        assertEquals(6, kind.mostPlayers());
        assertEquals(15, kind.emptyMinutes());
        assertTrue(kind.entrances().isEmpty() && kind.deployPoints().isEmpty() && kind.extracts().isEmpty());
    }

    @Test
    void allThreeWaysInAreRead() {
        InstanceKind kind = read(LEAST + ", \"deploy_points\": [{\"at\": \"yard\", \"name\": \"Yard\"}], \"extracts\": [\"roof\"], \"entrances\": [{\"type\": \"ferry\"},"
                + "{\"type\": \"place\", \"building\": \"apoc_facility:bunker\", \"at\": \"blast_door\"}, {\"type\": \"npc\", \"who\": \"apoc_trade:mages\"}]").getOrThrow();
        assertEquals(List.of("ferry", "place", "npc"), kind.entrances().stream().map(Entrance::type).toList());
        assertEquals(List.of("gate", "yard", "roof"), kind.marked());
    }

    @Test
    void misspeltFieldsAreSaid() {
        assertTrue(error(LEAST + ", \"extarcts\": []").contains("extarcts"));
        assertTrue(error(LEAST + ", \"deploy_points\": [{\"at\": \"yard\", \"nmae\": \"Yard\"}]").contains("nmae"));
        assertTrue(error(LEAST + ", \"entrances\": [{\"type\": \"train\"}]").contains("train"));
        assertTrue(read(LEAST + ", \"neoforge:conditions\": []").result().isPresent());
        assertTrue(read(LEAST.replace("3", "9")).error().isPresent());
    }
}
