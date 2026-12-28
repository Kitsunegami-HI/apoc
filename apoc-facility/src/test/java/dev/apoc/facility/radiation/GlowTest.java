package dev.apoc.facility.radiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class GlowTest {
    /** About as the icebreaker has it. */
    private static final Glow SHIP = new Glow(new Vec3(0, 5.5, 0), 3.5, 64, List.of(new Vec3(0, 9, -5), new Vec3(-40, 9, -5), new Vec3(-80, 11, -5)),
            List.of(new Vec3(-94, -3, -19), new Vec3(61, 45, 9)));

    @Test
    void allOfItMayBeLeftOut() throws Exception {
        Glow bare = Glow.CODEC.parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        assertEquals(new Glow(Vec3.ZERO, 3, 64, List.of(), List.of()), bare);
        assertTrue(bare.save().isEmpty());
        assertEquals(SHIP, Glow.CODEC.parse(NbtOps.INSTANCE, SHIP.save()).getOrThrow());
        // As the structure scripts and a command write it, in whole numbers or not.
        assertEquals(new Vec3(1, 2, 3), Glow.CODEC.parse(NbtOps.INSTANCE, TagParser.parseTag("{pit: [1, 2, 3]}")).getOrThrow().pit());
        assertTrue(Glow.CODEC.parse(NbtOps.INSTANCE, TagParser.parseTag("{pit: [1, 2]}")).isError());
        assertTrue(Glow.CODEC.parse(NbtOps.INSTANCE, TagParser.parseTag("{high: 4000}")).isError());
    }

    @Test
    void itTurnsAsBlocksDo() {
        Vec3 source = new Vec3(100.5, 40.5, -7.5);
        Glow one = new Glow(new Vec3(3, 1, -2), 3, 8, List.of(new Vec3(0, 0, -5)), List.of());
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Glow there = one.placed(source, facing);
            Vec3 front = Vec3.atLowerCornerOf(facing.getNormal()), right = Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
            assertEquals(0, source.add(front.scale(5)).distanceTo(there.pipes().getFirst()), 1e-9, facing.toString());
            assertEquals(0, source.add(front.scale(2)).add(right.scale(3)).add(0, 1, 0).distanceTo(there.pit()), 1e-9, facing.toString());
        }
    }

    @Test
    void theKnockingRunsAlongThePipes() {
        assertEquals(SHIP.pipes().getFirst(), SHIP.along(0));
        assertEquals(0, SHIP.pipes().getLast().distanceTo(SHIP.along(1)), 1e-9);
        assertEquals(-20, SHIP.along(20 / (40 + Math.sqrt(1604))).x, 1e-9);
        double was = 1;
        for (int i = 0; i <= 20; i++) {
            double x = SHIP.along(i / 20.0).x;
            assertTrue(x < was, "always on, never back: " + x);
            was = x;
        }
        assertEquals(new Vec3(4, 4, 4), new Glow(Vec3.ZERO, 3, 8, List.of(new Vec3(4, 4, 4)), List.of()).along(0.5));
    }

    /** From the stern to the bridge every knock is heard, the first to the last; outside only from near. */
    @Test
    void allAboardHearIt() {
        for (Vec3 ear : new Vec3[] {new Vec3(60, 8, 0), new Vec3(-52, 34, -5), new Vec3(-93, 10, -5), new Vec3(-50, -2, -15)}) {
            for (int i = 0; i <= 10; i++) assertTrue(SHIP.heard(ear, SHIP.along(i / 10.0)) >= Glow.ABOARD, ear + " at " + i);
        }
        assertEquals(1, SHIP.heard(SHIP.along(0), SHIP.along(0)));
        assertTrue(SHIP.heard(new Vec3(-20, 6, 30), SHIP.along(0.25)) > 0.3, "from the ice beside her");
        assertEquals(0, SHIP.heard(new Vec3(-20, 6, 120), SHIP.along(0.25)));
        // With no hull told, as far as the air carries.
        Glow open = new Glow(Vec3.ZERO, 3, 8, List.of(Vec3.ZERO), List.of());
        assertEquals(0.5, open.heard(new Vec3(Glow.CARRIES / 2, 0, 0), Vec3.ZERO));
        assertEquals(0, open.heard(new Vec3(Glow.CARRIES + 1, 0, 0), Vec3.ZERO));
    }

    @Test
    void itsSoundsAreThere() throws IOException {
        JsonObject sounds = read("sounds.json");
        for (String name : List.of("knock", "boil", "fade")) {
            JsonObject sound = sounds.getAsJsonObject("flare." + name);
            assertNotNull(sound, name);
            for (String lang : List.of("en_us", "zh_cn")) assertTrue(read("lang/" + lang + ".json").has(sound.get("subtitle").getAsString()), name + " in " + lang);
            for (JsonElement e : sound.getAsJsonArray("sounds")) {
                String file = e.getAsString().replace("apoc_facility:", "sounds/") + ".ogg";
                try (InputStream in = GlowTest.class.getResourceAsStream("/assets/apoc_facility/" + file)) {
                    assertNotNull(in, file);
                    assertEquals(1, in.readNBytes(40)[39], file + " is mono, or it would come from nowhere");
                }
            }
        }
    }

    private static JsonObject read(String file) throws IOException {
        try (InputStream in = GlowTest.class.getResourceAsStream("/assets/apoc_facility/" + file)) {
            assertNotNull(in, file);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
