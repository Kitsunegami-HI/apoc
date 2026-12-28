package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/**
 * 千两's lines in the lang files ({@link Lines}): both languages have the same keys, with the same {@code {placeholders}}
 * in each; every event's lines, and its quiet ones, count from 1 without a gap; the events she speaks have as many lines
 * as {@link Lines#COUNT} says, and quiet ones as {@link Lines#QUIET} says.
 */
class LinesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final Pattern KEY = Pattern.compile(Pattern.quote(Lines.PREFIX) + "([a-z0-9_]+)\\.(quiet\\.)?(\\d+)");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\w+}");

    /** Her lines in one language: key to line. */
    private static Map<String, String> lines(String language) throws Exception {
        Map<String, String> out = new TreeMap<>();
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("assets/apoc_companion/lang/" + language + ".json"), StandardCharsets.UTF_8)) {
            JsonObject json = GsonHelper.parse(r);
            for (String key : json.keySet()) if (key.startsWith(Lines.PREFIX)) out.put(key, json.get(key).getAsString());
        }
        return out;
    }

    private static List<String> placeholders(String line) {
        List<String> out = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(line);
        while (m.find()) out.add(m.group());
        out.sort(null);
        return out;
    }

    @Test
    void bothLanguagesHaveTheSameLinesAndPlaceholders() throws Exception {
        Map<String, String> zh = lines("zh_cn"), en = lines("en_us");
        assertFalse(zh.isEmpty(), "no lines in zh_cn");
        assertEquals(zh.keySet(), en.keySet(), "zh_cn and en_us have different line keys");
        for (String key : zh.keySet()) {
            assertEquals(placeholders(zh.get(key)), placeholders(en.get(key)), key + ": the placeholders differ");
            assertFalse(zh.get(key).isBlank() || en.get(key).isBlank(), key + " is blank");
            assertFalse(zh.get(key).contains("%") || en.get(key).contains("%"), key + " has a %, which the game would read as an argument");
        }
    }

    @Test
    void eachEventCountsFromOneWithoutAGap() throws Exception {
        Map<String, Set<Integer>> numbers = new TreeMap<>();
        for (String key : lines("zh_cn").keySet()) {
            Matcher m = KEY.matcher(key);
            assertTrue(m.matches(), "not a line key: " + key);
            numbers.computeIfAbsent(m.group(1) + (m.group(2) == null ? "" : ".quiet"), k -> new TreeSet<>()).add(Integer.parseInt(m.group(3)));
        }
        for (Map.Entry<String, Set<Integer>> e : numbers.entrySet()) {
            Set<Integer> want = new TreeSet<>();
            for (int n = 1; n <= e.getValue().size(); n++) want.add(n);
            assertEquals(want, e.getValue(), e.getKey() + " is not numbered from 1 without a gap");
        }
        // The 40 approved events, needs_bed (2026-12-19: ordered to one held off a surgery bed), ack_bed and bed_taken
        // (2026-12-19: sent to lie down in a bed), out_of_repairs (the same day: the last thing she had that mends armour
        // used), jammed and covering (the same day: her gun jammed in a fight; covering one whose gun is), and sidearm and
        // gun_broken (the same day: her sidearm drawn; her gun worn out).
        // Four further events for a pause, a meal, a valuable find and a full backpack.
        assertEquals(52, numbers.keySet().stream().filter(k -> !k.endsWith(".quiet")).count(), "the lines have 52 events");
    }

    @Test
    void theEventsSheSpeaksHaveTheirLines() throws Exception {
        Map<String, String> zh = lines("zh_cn");
        for (Map.Entry<String, Integer> e : Lines.COUNT.entrySet()) {
            for (int n = 1; n <= e.getValue(); n++) assertTrue(zh.containsKey(Lines.PREFIX + e.getKey() + "." + n), "no line " + n + " for " + e.getKey());
            assertFalse(zh.containsKey(Lines.PREFIX + e.getKey() + "." + (e.getValue() + 1)), e.getKey() + " has more lines than she picks from");
        }
        for (Map.Entry<String, Integer> e : Lines.QUIET.entrySet()) {
            for (int n = 1; n <= e.getValue(); n++) assertTrue(zh.containsKey(Lines.PREFIX + e.getKey() + ".quiet." + n), "no quiet line " + n + " for " + e.getKey());
            assertFalse(zh.containsKey(Lines.PREFIX + e.getKey() + ".quiet." + (e.getValue() + 1)), e.getKey() + " has more quiet lines than she picks from");
        }
        // And every event with quiet lines in the files is one she says quietly.
        for (String key : zh.keySet()) {
            Matcher m = KEY.matcher(key);
            if (m.matches() && m.group(2) != null && Lines.COUNT.containsKey(m.group(1))) assertTrue(Lines.QUIET.containsKey(m.group(1)), m.group(1) + "'s quiet lines go unsaid");
        }
    }
}
