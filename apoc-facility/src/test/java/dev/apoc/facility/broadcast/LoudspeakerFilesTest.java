package dev.apoc.facility.broadcast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/** What the loudspeakers have to say, as shipped (tools/audio writes it): each take has its two sounds, as long as the table says. */
class LoudspeakerFilesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    private static final Path SOUNDS = RESOURCES.resolve("assets/apoc_facility/sounds/loudspeaker");

    private static JsonObject json(Path p) throws IOException {
        try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            return GsonHelper.parse(r);
        }
    }

    private static Map<String, Broadcast> kinds() throws IOException {
        Map<String, Broadcast> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(RESOURCES.resolve("data/apoc_facility/apoc_facility/broadcast"))) {
            for (Path f : files.toList()) out.put(f.getFileName().toString().replace(".json", ""), Broadcast.CODEC.parse(JsonOps.INSTANCE, json(f)).getOrThrow());
        }
        return out;
    }

    @Test
    void eachTakeHasItsSounds() throws IOException {
        JsonObject events = json(RESOURCES.resolve("assets/apoc_facility/sounds.json"));
        JsonObject english = json(RESOURCES.resolve("assets/apoc_facility/lang/en_us.json")), chinese = json(RESOURCES.resolve("assets/apoc_facility/lang/zh_cn.json"));
        Set<String> used = new TreeSet<>();
        for (Broadcast kind : kinds().values()) for (Broadcast.Take take : kind.takes()) for (String far : List.of("", "_far")) {
            String event = take.sound().getPath() + far;
            JsonObject sound = events.getAsJsonObject(event);
            assertTrue(sound != null, "no sound event " + event);
            assertEquals(far.isEmpty(), sound.has("subtitle"), event + ": the voice has the subtitle, its echo has none");
            if (sound.has("subtitle")) assertTrue(english.has(sound.get("subtitle").getAsString()) && chinese.has(sound.get("subtitle").getAsString()));
            String file = sound.getAsJsonArray("sounds").get(0).getAsJsonObject().get("name").getAsString().replace("apoc_facility:loudspeaker/", "") + ".ogg";
            used.add(file);
            check(SOUNDS.resolve(file), take.ticks());
        }
        try (Stream<Path> files = Files.list(SOUNDS)) {
            assertEquals(used, files.map(p -> p.getFileName().toString()).collect(Collectors.toCollection(TreeSet::new)));
        }
        assertEquals("远处的广播", chinese.get("subtitles.apoc_facility.loudspeaker").getAsString());
    }

    @Test
    void theTuneIsAtFiveAndTheSirenIsRarest() throws IOException {
        Map<String, Broadcast> kinds = kinds();
        assertEquals(Set.of("tune", "announcement", "machine", "siren"), kinds.keySet());
        kinds.forEach((id, kind) -> assertEquals(id.equals("tune") ? Optional.of(11000) : Optional.empty(), kind.daily(), id));
        kinds.forEach((id, kind) -> assertTrue(id.equals("siren") || kind.weight() > kinds.get("siren").weight(), id));
        assertTrue(kinds.get("siren").weight() > 0);
        // None is so long that it runs into the tune.
        for (Broadcast kind : kinds.values()) for (Broadcast.Take take : kind.takes()) assertTrue(take.ticks() + Broadcasts.LEAD < Airtimes.CLEAR, take.toString());
    }

    @Test
    void oneIsLoudUnderThePoleAndDullFarOff() {
        float before = 2;
        for (int off = 0; off <= Speakers.REACH; off += 5) {
            assertTrue(Speakers.loud(off) < before || off <= 5, "louder at " + off);
            before = Speakers.loud(off);
        }
        assertTrue(Speakers.loud(5) > 0.9f && Speakers.loud(100) > 0.1f && Speakers.loud(Speakers.REACH) == 0);
        assertTrue(Speakers.plain(5) == 1 && Speakers.plain(100) == 0);
    }

    /** Mono Ogg Vorbis of 44.1 kHz, and as long as said. */
    private static void check(Path f, int ticks) throws IOException {
        byte[] b = Files.readAllBytes(f);
        String name = f.getFileName().toString();
        int body = 27 + (b[26] & 0xFF);
        assertEquals("vorbis", new String(b, body + 1, 6, StandardCharsets.US_ASCII), name + " is not Vorbis");
        assertEquals(1, b[body + 11], name + " is not mono");
        assertEquals(44100, le(b, body + 12, 4), name);
        int last = b.length - 4;
        while (!(b[last] == 'O' && b[last + 1] == 'g' && b[last + 2] == 'g' && b[last + 3] == 'S')) last--;
        int runs = (int) Math.ceil(le(b, last + 6, 8) * 20.0 / 44100);
        assertTrue(Math.abs(runs - ticks) <= 1, name + " runs " + runs + " ticks, its table says " + ticks);
    }

    private static long le(byte[] b, int at, int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) v = v << 8 | b[at + i] & 0xFF;
        return v;
    }
}
