package dev.apoc.facility.crossing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

/** How a level crossing rings, and for whom. */
class RingingTest {
    private static final int DRAWN = 4000;

    @Test
    void theLampsBlinkInTurnAndAreDarkAfter() {
        RandomSource random = RandomSource.create(5);
        for (Ringing.Kind kind : Ringing.Kind.values()) for (int n = 0; n < 200; n++) {
            Ringing r = Ringing.of(1000, kind, random);
            assertEquals(-1, r.lamp(-1));
            assertEquals(0, r.lamp(0));
            int turns = 0;
            for (int t = 1; t < r.length(); t++) {
                assertTrue(r.lamp(t) == 0 || r.lamp(t) == 1, "one of them is lit all the while");
                if (r.lamp(t) != r.lamp(t - 1)) turns++;
            }
            assertTrue(turns >= r.bell() / Ringing.BLINK - 1, "they change over about every half second");
            assertEquals(-1, r.lamp(r.length()));
            assertEquals(-1, r.lamp(r.length() + 5000));
        }
    }

    @Test
    void theRailsSwellForHalfAMinuteAndNothingComes() {
        RandomSource random = RandomSource.create(6);
        for (int n = 0; n < 500; n++) {
            Ringing r = Ringing.of(0, Ringing.Kind.WHOLE, random);
            assertTrue(r.hum() >= 25 * 20 && r.hum() <= 35 * 20, "for " + r.hum() + " ticks");
            assertEquals(0, r.near(Ringing.RAILS));
            for (int t = 1; t < r.bell(); t++) assertTrue(r.near(t) >= r.near(t - 1));
            assertTrue(r.near(r.bell() - 1) > 0.99);
            assertEquals(0, r.near(r.bell()), "then it is cut off");
            // Three more strokes, each later after the one before than the bell's own pace, 9.2 ticks, and later than that before.
            int[] at = new int[3];
            for (int t = r.bell(); t < r.length(); t++) if (r.last(t) > r.last(t - 1)) at[r.last(t) - 1] = t;
            assertEquals(3, r.last(r.length()));
            assertTrue(at[0] - r.bell() > 9 && at[1] - at[0] > at[0] - r.bell() && at[2] - at[1] > at[1] - at[0]);
        }
    }

    @Test
    void sometimesItIsTheBellAloneAndSometimesItBreaksOff() {
        RandomSource random = RandomSource.create(7);
        Map<Ringing.Kind, Integer> many = new EnumMap<>(Ringing.Kind.class);
        for (int n = 0; n < DRAWN; n++) {
            Ringing r = Ringing.draw(n, random);
            many.merge(r.kind(), 1, Integer::sum);
            assertEquals(r, Ringing.CODEC.parse(JsonOps.INSTANCE, Ringing.CODEC.encodeStart(JsonOps.INSTANCE, r).getOrThrow()).getOrThrow());
            assertTrue(r.length() <= 45 * 20, "it is over within " + r.length() + " ticks");
            if (r.kind() == Ringing.Kind.BELL) assertEquals(0, r.near(r.bell() - 1));
            if (r.kind() == Ringing.Kind.CUT) {
                assertEquals(r.bell(), r.length());
                assertEquals(0, r.last(r.length()));
                assertTrue(r.near(r.bell() - 1) > 0.3 && r.near(r.bell() - 1) < 0.8, "in the middle");
            }
        }
        assertEquals(0.65, many.get(Ringing.Kind.WHOLE) / (double) DRAWN, 0.04);
        assertEquals(0.2, many.get(Ringing.Kind.BELL) / (double) DRAWN, 0.03);
        assertEquals(0.15, many.get(Ringing.Kind.CUT) / (double) DRAWN, 0.03);
    }

    @Test
    void itRingsForWhoeverStaysOrTurnsAway() {
        Visit stays = new Visit(0, true, false, 100);
        assertFalse(stays.now(99, 12));
        assertTrue(stays.now(100, 12));
        Visit leaves = new Visit(0, true, true, 100);
        for (int t = 0; t < 2000; t += 10) assertFalse(leaves.now(t, 14 + t / 1000.0), "not while they stay");
        assertTrue(leaves.now(2000, 14 + Visit.AWAY + 1));
        assertFalse(new Visit(0, true, true, 100).now(Visit.LEAST - 1, 100), "nobody just runs past it");
        Visit unlucky = new Visit(0, false, false, 0);
        assertFalse(unlucky.now(5000, 5) || unlucky.now(5010, 40));
    }

    @Test
    void aboutOnceInThreeVisitsAndMoreByNight() {
        double all = 0;
        for (int t = 0; t < 24000; t += 100) all += Visit.chance(0.33, t) / 240;
        assertEquals(0.33, all, 0.02);
        assertTrue(Visit.chance(0.33, 18000) > 2 * Visit.chance(0.33, 6000) && Visit.chance(0.33, 12500) == Visit.chance(0.33, 18000));
        RandomSource random = RandomSource.create(8);
        int rung = 0;
        for (int n = 0; n < DRAWN; n++) if (Visit.draw(0, 0.33, random).rings()) rung++;
        assertEquals(0.33, rung / (double) DRAWN, 0.03);
    }

    /** Every sound of it has its file and says what it is in both languages; and what the block looks like knows nothing of all this. */
    @Test
    void itsSoundsAreThereAndItLooksAsItDid() throws IOException {
        JsonObject sounds = read("sounds.json");
        for (String name : List.of("bell", "stroke", "relay", "rails", "gust")) {
            JsonObject sound = sounds.getAsJsonObject("crossing." + name);
            assertNotNull(sound, name);
            for (String lang : List.of("en_us", "zh_cn")) assertTrue(read("lang/" + lang + ".json").has(sound.get("subtitle").getAsString()), name + " in " + lang);
            for (JsonElement e : sound.getAsJsonArray("sounds")) {
                String file = e.getAsJsonObject().get("name").getAsString().replace("apoc_facility:", "sounds/") + ".ogg";
                try (InputStream in = RingingTest.class.getResourceAsStream("/assets/apoc_facility/" + file)) {
                    assertNotNull(in, file);
                    byte[] head = in.readNBytes(40);
                    assertEquals(1, head[39], file + " is mono, or it would be heard everywhere alike");
                }
            }
        }
        for (String look : read("blockstates/level_crossing_signal.json").getAsJsonObject("variants").keySet()) assertFalse(look.contains(CrossingSignalBlock.RINGING.getName()), look);
        assertNotEquals(0, sounds.size());
    }

    private static JsonObject read(String file) throws IOException {
        try (InputStream in = RingingTest.class.getResourceAsStream("/assets/apoc_facility/" + file)) {
            assertNotNull(in, file);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
