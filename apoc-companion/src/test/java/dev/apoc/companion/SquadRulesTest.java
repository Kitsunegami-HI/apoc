package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.apoc.companion.brain.Halt;
import dev.apoc.companion.brain.LineOfFire;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Specialty;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * The squad's smaller rules by their numbers: a player's line of fire (15° each side, 30 blocks); the halts at 3, 8 and 30
 * seconds; 千两's character as the data has her; a line not said twice in a row.
 */
class SquadRulesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final Vec3 EYE = new Vec3(0, 1.6, 0), SOUTH = new Vec3(0, 0, 1);

    @Test
    void theLineOfFireIsAConeAhead() {
        assertTrue(LineOfFire.in(EYE, SOUTH, new Vec3(0, 1.6, 10), 0));
        assertTrue(LineOfFire.in(EYE, SOUTH, new Vec3(2.5, 1.6, 10), 0), "14° off the line is in it");
        assertFalse(LineOfFire.in(EYE, SOUTH, new Vec3(3.0, 1.6, 10), 0), "17° off the line is out of it");
        assertFalse(LineOfFire.in(EYE, SOUTH, new Vec3(0, 1.6, 31), 0), "past 30 blocks is out of it");
        assertFalse(LineOfFire.in(EYE, SOUTH, new Vec3(0, 1.6, -3), 0), "behind him is out of it");
        // Close by, her body: along the line she is in it however near.
        AABB near = new AABB(-0.3, 0, 1.2, 0.3, 1.6, 1.8);
        assertTrue(LineOfFire.in(EYE, SOUTH, near));
        assertFalse(LineOfFire.in(EYE, SOUTH, near.move(1.5, 0, 0)), "beside him is out of it");
        assertEquals(1, LineOfFire.wayOut(EYE, SOUTH, new Vec3(-0.5, 1.6, 5)), "the way out is not the near side");
        assertEquals(-1, LineOfFire.wayOut(EYE, SOUTH, new Vec3(0.5, 1.6, 5)));
    }

    @Test
    void theHaltsComeAtThreeEightAndThirtySeconds() {
        assertEquals(Halt.MOVING, Halt.of(59, false));
        assertEquals(Halt.WATCH, Halt.of(60, false));
        assertEquals(Halt.RING, Halt.of(160, false));
        assertEquals(Halt.RING, Halt.of(599, false));
        assertEquals(Halt.REST, Halt.of(600, false));
        assertEquals(Halt.RING, Halt.of(6000, true), "they rest with an enemy known");
    }

    @Test
    void senryouProvidesFireSupport() throws Exception {
        JsonElement json;
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("data/apoc_companion/apoc_companion/characters/senryou.json"))) {
            json = GsonHelper.parse(r);
        }
        Persona her = Persona.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Specialty.SUPPORT, her.specialty(), "Senryou provides fire support");
        assertEquals(Lines.PREFIX, her.lines() + ".", "her lines are not the lang files' 千两 lines");
        assertEquals("apoc_companion.senryou", her.name());
        assertEquals(Persona.DEFAULT, her, "the stand-in for a character not in the data is not 千两");
        RandomSource random = RandomSource.create(5);
        for (int i = 0; i < 100; i++) {
            int t = her.reactionTicks(random);
            assertTrue(t >= 4 && t <= 12, "from an order to moving in " + t + " ticks, not 0.2-0.6 s");
        }
        assertTrue(Persona.CODEC.parse(JsonOps.INSTANCE, GsonHelper.parse("{\"name\":\"a\",\"lines\":\"b\",\"specialty\":\"medic\",\"reaction\":[0.6,0.2]}")).isError(),
                "a reaction quicker at its slowest read");
    }

    @Test
    void theSameLineIsNotSaidTwiceInARow() {
        RandomSource random = RandomSource.create(9);
        int last = 0;
        for (int i = 0; i < 200; i++) {
            int n = Lines.pick(Lines.REST_CHAT, false, last, random);
            assertTrue(n >= 1 && n <= 8 && n != last, "line " + n + " after " + last);
            last = n;
        }
        assertEquals(0, Lines.pick("no_such_event", false, 0, random));
        assertTrue(Lines.count(Lines.ACK_MOVE, true) == 3 && Lines.count(Lines.ACK_FOCUS, true) == 0, "the quiet lines are not the table's");
        assertEquals("apoc_companion.line.senryou.ack_move.quiet.2", Lines.key("apoc_companion.line.senryou", Lines.ACK_MOVE, true, 2));
    }
}
