package dev.apoc.guns.round;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class RoundsTest {
    private static final Optional<ResourceLocation> AP = Optional.of(ResourceLocation.parse("test:ap")), HP = Optional.of(ResourceLocation.parse("test:hp"));
    private static final Optional<ResourceLocation> NONE = Optional.empty();

    /** "2AP 3." is two armour-piercing ones and then three ordinary ones. */
    private static Rounds rounds(String text) {
        Rounds rounds = Rounds.NONE;
        for (String run : text.isEmpty() ? new String[0] : text.split(" ")) {
            String kind = run.replaceAll("\\d", "");
            rounds = rounds.then(Rounds.of(kind.equals("AP") ? AP : kind.equals("HP") ? HP : NONE, Integer.parseInt(run.replaceAll("\\D", ""))));
        }
        return rounds;
    }

    @Test
    void alikeOnesAreOneRun() {
        assertEquals(1, rounds("2AP 3AP").runs().size());
        assertEquals(rounds("5AP"), rounds("2AP 3AP"));
        assertEquals(rounds("2AP 1. 3AP"), rounds("2AP 0HP 1. 3AP"));
        assertEquals(6, rounds("2AP 1. 3AP").size());
        assertEquals(5, rounds("2AP 1. 3AP").special());
        assertTrue(rounds("7.").ordinary() && Rounds.NONE.ordinary() && !rounds("7. 1AP").ordinary());
    }

    @Test
    void partsOfThem() {
        Rounds all = rounds("2AP 3. 4HP");
        assertEquals(rounds("1AP 2."), all.part(1, 3));
        assertEquals(rounds("1. 4HP"), all.after(4));
        assertEquals(all, all.part(0, 100));
        assertEquals(Rounds.NONE, all.after(9));
        assertEquals(Rounds.NONE, all.part(3, 0));
        assertEquals(AP, all.next());
        assertEquals(NONE, all.after(2).next());
    }

    /** The first is fired first. */
    @Test
    void firedFromTheFront() {
        assertEquals(rounds("1AP 3."), rounds("2AP 3.").counted(4, 1, Rounds.NONE));
        assertEquals(rounds("3."), rounds("2AP 3.").counted(3, 0, Rounds.NONE));
        assertEquals(Rounds.NONE, rounds("2AP 3.").counted(0, 0, Rounds.NONE));
        assertEquals(rounds("2AP 3."), rounds("2AP 3.").counted(5, 0, rounds("9HP")));
    }

    /** What goes in last is fired first; but under the one in the chamber. */
    @Test
    void loadedOnTop() {
        assertEquals(rounds("3HP 2AP 4."), rounds("4.").counted(9, 0, rounds("2AP 3HP")));
        assertEquals(rounds("1. 3HP 2AP 3."), rounds("4.").counted(9, 1, rounds("2AP 3HP")));
        assertEquals(rounds("3HP 2AP"), Rounds.NONE.counted(5, 1, rounds("2AP 3HP")));
        assertEquals(rounds("1AP 1HP"), rounds("1AP").counted(2, 1, rounds("1HP")));
    }

    /** Where it has more than was taken for it, the rest are ordinary; where less, the rest were not loaded. */
    @Test
    void asManyAsItSays() {
        assertEquals(rounds("3. 2AP 1HP"), rounds("1HP").counted(6, 0, rounds("2AP")));
        assertEquals(rounds("2AP 1HP"), rounds("1HP").counted(3, 0, rounds("5AP")));
        assertEquals(rounds("4."), Rounds.NONE.counted(4, 1, Rounds.NONE));
    }

    @Test
    void readBack() {
        Rounds all = rounds("2AP 3. 4HP");
        assertEquals(all, Rounds.CODEC.parse(JsonOps.INSTANCE, Rounds.CODEC.encodeStart(JsonOps.INSTANCE, all).getOrThrow()).getOrThrow());
    }

    @Test
    void changes() {
        assertEquals(3F, change("{\"multiply\": 1.5}").of(2F));
        assertEquals(1, change("{\"multiply\": 1.5}").of(1), "whole numbers are rounded down");
        assertEquals(4, change("{\"multiply\": 1.5}").of(3));
        assertEquals(2.5F, change("{\"add\": 0.5}").of(2F));
        assertEquals(1, change("1").of(8));
        assertEquals(true, change("true").of(false));
        assertEquals(false, change("false").of(true));
        assertEquals(40, change("40").of(2));
        for (String json : new String[] {"{\"multiply\": 1.5}", "1", "true"}) {
            Change change = change(json);
            assertEquals(change, Change.CODEC.parse(JsonOps.INSTANCE, Change.CODEC.encodeStart(JsonOps.INSTANCE, change).getOrThrow()).getOrThrow());
        }
    }

    private static Change change(String json) {
        return Change.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }
}
