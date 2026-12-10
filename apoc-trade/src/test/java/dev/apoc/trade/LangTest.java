package dev.apoc.trade;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Both language files have the same keys, and every key the code (outside the dev-only scenes) or the data names is in them. */
class LangTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));

    @Test
    void bothLanguagesNameEveryKeyTheCodeUses() throws IOException {
        Set<String> used = new HashSet<>();
        // Keys the code builds from a prefix ("apoc_trade.category." + key) end with a dot and are not checked.
        Pattern key = Pattern.compile("\"(apoc_trade[.][a-z0-9_.]*[a-z0-9_])\"");
        Path sources = RESOURCES.getParent().resolve("java");
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java") && !p.toString().contains("gametest")).toList()) {
                Matcher m = key.matcher(Files.readString(f));
                while (m.find()) used.add(m.group(1));
            }
        }
        try (Stream<Path> files = Files.walk(RESOURCES.resolve("data/apoc_trade/apoc_trade"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                Matcher m = key.matcher(Files.readString(f));
                while (m.find()) used.add(m.group(1));
            }
        }
        assertTrue(used.size() > 50, "found only " + used.size() + " keys under " + sources);
        Set<String> first = null;
        for (String lang : new String[] {"en_us", "zh_cn"}) {
            JsonObject names = JsonParser.parseString(Files.readString(RESOURCES.resolve("assets/apoc_trade/lang/" + lang + ".json"))).getAsJsonObject();
            for (String k : used) assertTrue(names.has(k), lang + " has no " + k);
            if (first == null) first = names.keySet();
            else assertEquals(first, names.keySet(), "both languages have the same keys");
        }
    }
}
