package dev.apoc.companion.speech;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.companion.Lines;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

/**
 * The companions' voices as shipped (tools/audio writes them; speech.VoiceTable, speech.Reactions): every recording in a
 * character's table has its sound event and its file, and only those; every recorded line is a line of hers, in both
 * languages; every file is mono Ogg Vorbis (the game places only mono sounds in the world) and runs as long as the table
 * says; 千两 has every kind of sound the game makes. And the picking: recorded lines first, a take not the one before.
 */
class VoicesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final Path ASSETS = RESOURCES.resolve("assets/apoc_companion");
    private static final Path VOICES = RESOURCES.resolve("data/apoc_companion/apoc_companion/voices");

    private static JsonObject json(Path p) throws IOException {
        try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            return GsonHelper.parse(r);
        }
    }

    /** Each character's voice: her id's path to her table. */
    private static Map<String, VoiceTable> tables() throws IOException {
        Map<String, VoiceTable> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(VOICES)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonElement j = json(f);
                out.put(f.getFileName().toString().replace(".json", ""), VoiceTable.CODEC.parse(JsonOps.INSTANCE, j).getOrThrow());
            }
        }
        return out;
    }

    /** The file a sound event plays (its only sound), as sounds.json has it. */
    private static Path file(JsonObject sounds, ResourceLocation event) {
        JsonObject e = sounds.getAsJsonObject(event.getPath());
        assertTrue(e != null, "no sound event " + event);
        String name = e.getAsJsonArray("sounds").get(0).getAsJsonObject().get("name").getAsString();
        ResourceLocation n = ResourceLocation.parse(name);
        return ASSETS.resolve("sounds/" + n.getPath() + ".ogg");
    }

    @Test
    void everyRecordingIsInTheGameAndNothingElse() throws IOException {
        JsonObject sounds = json(ASSETS.resolve("sounds.json"));
        JsonObject zh = json(ASSETS.resolve("lang/zh_cn.json")), en = json(ASSETS.resolve("lang/en_us.json"));
        Map<String, VoiceTable> tables = tables();
        assertTrue(tables.containsKey("senryou"), "千两 has no voice");
        Set<String> events = new HashSet<>();
        Set<Path> files = new HashSet<>();
        for (Map.Entry<String, VoiceTable> t : tables.entrySet()) {
            ResourceLocation who = ResourceLocation.fromNamespaceAndPath("apoc_companion", t.getKey());
            String prefix = json(RESOURCES.resolve("data/apoc_companion/apoc_companion/characters/" + t.getKey() + ".json")).get("lines").getAsString();
            for (String line : t.getValue().lines().keySet()) {
                String[] parts = line.split("\\.");
                boolean quiet = parts.length == 3;
                String event = parts[0];
                int n = Integer.parseInt(parts[parts.length - 1]);
                assertTrue(n >= 1 && n <= Lines.count(event, quiet), who + ": " + line + " is not one of her lines");
                String key = prefix + "." + line;
                assertTrue(zh.has(key) && en.has(key), who + ": " + key + " is not in both languages");
                ResourceLocation sound = VoiceTable.lineSound(who, event, quiet, n);
                events.add(sound.getPath());
                files.add(file(sounds, sound));
            }
            for (Map.Entry<String, List<Integer>> r : t.getValue().reactions().entrySet()) {
                for (int n = 1; n <= r.getValue().size(); n++) {
                    ResourceLocation sound = VoiceTable.reactionSound(who, r.getKey(), n);
                    events.add(sound.getPath());
                    files.add(file(sounds, sound));
                }
            }
        }
        for (Path f : files) assertTrue(Files.isRegularFile(f), "missing " + RESOURCES.relativize(f));
        for (String e : sounds.keySet()) if (e.startsWith("voice.")) assertTrue(events.contains(e), "sound event " + e + " is in no character's voice");
        try (Stream<Path> all = Files.walk(ASSETS.resolve("sounds/voice"))) {
            for (Path f : all.filter(p -> p.toString().endsWith(".ogg")).toList()) assertTrue(files.contains(f), RESOURCES.relativize(f) + " is played by nothing");
        }
    }

    @Test
    void everyRecordingIsMonoAndAsLongAsItsTableSays() throws IOException {
        JsonObject sounds = json(ASSETS.resolve("sounds.json"));
        for (Map.Entry<String, VoiceTable> t : tables().entrySet()) {
            ResourceLocation who = ResourceLocation.fromNamespaceAndPath("apoc_companion", t.getKey());
            for (Map.Entry<String, Integer> line : t.getValue().lines().entrySet()) {
                String[] parts = line.getKey().split("\\.");
                Path f = file(sounds, VoiceTable.lineSound(who, parts[0], parts.length == 3, Integer.parseInt(parts[parts.length - 1])));
                check(f, line.getValue());
            }
            for (Map.Entry<String, List<Integer>> r : t.getValue().reactions().entrySet()) {
                for (int n = 1; n <= r.getValue().size(); n++) check(file(sounds, VoiceTable.reactionSound(who, r.getKey(), n)), r.getValue().get(n - 1));
            }
        }
    }

    /** {@code f} is mono Ogg Vorbis, {@code ticks} long (to a tick). */
    private static void check(Path f, int ticks) throws IOException {
        byte[] b = Files.readAllBytes(f);
        String name = RESOURCES.relativize(f).toString();
        assertEquals("OggS", new String(b, 0, 4, StandardCharsets.US_ASCII), name + " is not Ogg");
        // The first page holds the identification header: type 1, "vorbis", version, channels, rate.
        int body = 27 + (b[26] & 0xFF);
        assertEquals(1, b[body], name + ": no Vorbis header");
        assertEquals("vorbis", new String(b, body + 1, 6, StandardCharsets.US_ASCII), name + " is not Vorbis");
        assertEquals(1, b[body + 11], name + " is not mono");
        long rate = le(b, body + 12, 4);
        // The last page's granule position: how many samples there are.
        int last = -1;
        for (int i = b.length - 4; i >= 0; i--) {
            if (b[i] == 'O' && b[i + 1] == 'g' && b[i + 2] == 'g' && b[i + 3] == 'S') {
                last = i;
                break;
            }
        }
        long samples = le(b, last + 6, 8);
        int runs = (int) Math.ceil(samples * 20.0 / rate);
        assertTrue(Math.abs(runs - ticks) <= 1, name + " runs " + runs + " ticks, its table says " + ticks);
    }

    private static long le(byte[] b, int at, int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) v = (v << 8) | (b[at + i] & 0xFF);
        return v;
    }

    @Test
    void senryouHasEverySoundTheGameMakes() throws IOException {
        VoiceTable senryou = tables().get("senryou");
        for (String kind : Reactions.KINDS.keySet()) assertTrue(senryou.takes(kind) > 0, "千两 has no " + kind);
    }

    @Test
    void recordedLinesAreFoundByTheirEvent() {
        VoiceTable t = new VoiceTable(Map.of("contact.1", 20, "contact_reply.2", 30, "ack_move.quiet.3", 40, "ack_move.2", 50), Map.of("hurt", List.of(9, 16)));
        assertEquals(List.of(1), t.voiced("contact", false));
        assertEquals(List.of(2), t.voiced("contact_reply", false));
        assertEquals(List.of(3), t.voiced("ack_move", true));
        assertEquals(List.of(2), t.voiced("ack_move", false));
        assertEquals(List.of(), t.voiced("reloading", false));
        assertEquals(40, t.lineTicks("ack_move", true, 3));
        assertEquals(0, t.lineTicks("ack_move", false, 3));
        assertEquals(16, t.reactionTicks("hurt", 2));
        assertEquals(0, t.reactionTicks("hurt", 3));
        assertEquals(ResourceLocation.parse("apoc_companion:voice.senryou.ack_move.quiet.3"),
                VoiceTable.lineSound(ResourceLocation.parse("apoc_companion:senryou"), "ack_move", true, 3));
        assertEquals(ResourceLocation.parse("apoc_companion:voice.senryou.react.hurt.2"),
                VoiceTable.reactionSound(ResourceLocation.parse("apoc_companion:senryou"), "hurt", 2));
    }

    @Test
    void picksFromWhatIsPreferredNotTheOneBefore() {
        RandomSource random = RandomSource.create(7);
        for (int i = 0; i < 200; i++) {
            assertEquals(4, Lines.pick(Lines.ACK_FOLLOW, false, 4, List.of(4), random), "the one recorded line, even said last time");
            int n = Lines.pick(Lines.ACK_FOLLOW, false, 2, List.of(1, 2, 3), random);
            assertTrue(n == 1 || n == 3, "not one preferred and new: " + n);
            int any = Lines.pick(Lines.ACK_FOLLOW, false, 2, List.of(9), random);
            assertTrue(any >= 1 && any <= 4 && any != 2, "none preferred is a line: any but the last, " + any);
            int take = Reactions.other(3, 2, random);
            assertTrue(take >= 1 && take <= 3 && take != 2, "a take again: " + take);
            assertEquals(1, Reactions.other(1, 1, random));
        }
        assertFalse(Lines.pick(Lines.ACK_FOLLOW, false, 0, List.of(), random) == 0, "no line");
    }
}
