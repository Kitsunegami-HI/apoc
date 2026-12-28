package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class SkillsTest {
    @Test
    void withoutAProviderNobodyLearnsAnything() {
        Skills absent = Skills.KEY.absent();
        absent.did(null, Skills.RIFLE, 1000);
        absent.endow(null, Map.of(Skills.RIFLE, new Skills.Grade(6, 12)));
        for (ResourceLocation skill : Skills.ALL) {
            assertEquals(0, absent.level(null, skill));
            for (ResourceLocation what : Skills.WHAT) assertEquals(1, absent.times(null, skill, what));
        }
    }

    @Test
    void aGradeGoesUp() {
        assertEquals(6, new Skills.Grade(6, 12).start());
        assertThrows(IllegalArgumentException.class, () -> new Skills.Grade(6, 5));
        assertThrows(IllegalArgumentException.class, () -> new Skills.Grade(-1, 5));
    }

    @Test
    void everyNameIsItsOwnAndTranslated() throws Exception {
        assertEquals(Skills.ALL.size() + Skills.WHAT.size(), new HashSet<>(java.util.stream.Stream.concat(Skills.ALL.stream(), Skills.WHAT.stream()).toList()).size());
        for (String lang : List.of("en_us", "zh_cn")) {
            JsonObject said = JsonParser.parseString(Files.readString(Path.of(System.getProperty("apoc.resources"), "assets/apoc/lang", lang + ".json"))).getAsJsonObject();
            for (ResourceLocation id : Skills.ALL) assertTrue(said.has(Skills.name(id)), lang + " has not " + Skills.name(id));
            for (ResourceLocation id : Skills.WHAT) assertTrue(said.has(Skills.name(id)), lang + " has not " + Skills.name(id));
        }
    }
}
