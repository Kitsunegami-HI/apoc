package dev.apoc.guns.calibre;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.guns.calibre.Calibres.Fold;
import dev.apoc.guns.calibre.Calibres.Table;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class CalibresTest {
    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("test", name);
    }

    private static Calibre calibre(String ammo, String... same) {
        return new Calibre(id(ammo), Arrays.stream(same).map(CalibresTest::id).toList(), Map.of());
    }

    private static Fold into(String ammo) {
        return new Fold(id(ammo), Optional.empty());
    }

    /** Each of a calibre's others becomes its own; and what the calibre says is a special round becomes that. */
    @Test
    void ammunitionIsFolded() {
        Table table = Table.of(Map.of(id("556"), new Calibre(id("556"), List.of(id("warmage"), id("m995")), Map.of(id("m995"), id("armor_piercing"))),
                id("9mm"), calibre("9mm", "pso")));
        assertEquals(Map.of(id("warmage"), into("556"), id("m995"), new Fold(id("556"), Optional.of(id("armor_piercing"))), id("pso"), into("9mm")), table.folds());
        assertEquals(null, table.fold(id("556")));
        assertEquals(null, table.fold(null));
    }

    /** Two files of one calibre are both read. */
    @Test
    void oneCalibreInTwoFiles() {
        assertEquals(Map.of(id("a"), into("x"), id("b"), into("x")), Table.of(Map.of(id("one"), calibre("x", "a"), id("two"), calibre("x", "b"))).folds());
    }

    /** One that folds another calibre's own ammunition, which would make a chain of them, or its own, is left out; the rest are read. */
    @Test
    void aChainIsLeftOut() {
        assertEquals(Map.of(id("z"), into("y")), Table.of(Map.of(id("a"), calibre("x", "y"), id("b"), calibre("y", "z"))).folds());
        assertEquals(Map.of(id("z"), into("y")), Table.of(Map.of(id("b"), calibre("x", "y"), id("a"), calibre("y", "z"))).folds(), "which comes first is no matter");
        assertEquals(Map.of(), Table.of(Map.of(id("a"), calibre("x", "x"))).folds());
    }

    /** Ammunition two calibres fold is the first's, by the file's name; the other is left out, all of it. */
    @Test
    void whatTwoFoldIsTheFirsts() {
        assertEquals(Map.of(id("y"), into("x")), Table.of(Map.of(id("a"), calibre("x", "y"), id("b"), calibre("w", "v", "y"))).folds());
        assertEquals(Map.of(id("y"), into("w"), id("v"), into("w")), Table.of(Map.of(id("b"), calibre("x", "y"), id("a"), calibre("w", "v", "y"))).folds());
    }

    /** A file that says what becomes of ammunition it does not fold does not parse. */
    @Test
    void roundsAreOfTheSame() {
        JsonElement good = JsonParser.parseString("{\"ammo\": \"test:x\", \"same\": [\"test:y\"], \"rounds\": {\"test:y\": \"test:ap\"}}");
        JsonElement bad = JsonParser.parseString("{\"ammo\": \"test:x\", \"same\": [\"test:y\"], \"rounds\": {\"test:z\": \"test:ap\"}}");
        assertEquals(new Calibre(id("x"), List.of(id("y")), Map.of(id("y"), id("ap"))), Calibre.CODEC.parse(JsonOps.INSTANCE, good).getOrThrow());
        assertTrue(Calibre.CODEC.parse(JsonOps.INSTANCE, bad).isError());
        assertEquals(Map.of(), Calibre.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"ammo\": \"test:x\", \"same\": []}")).getOrThrow().rounds());
    }

    /** Guns of folded ammunition take the calibre's, in copies of their data; the files given are as they were, and so are other guns and what is not a gun. */
    @Test
    void theGunsTakeTheirCalibre() {
        Table table = Table.of(Map.of(id("x"), calibre("x", "y")));
        JsonObject folded = JsonParser.parseString("{\"ammo\": \"test:y\", \"ammo_amount\": 30, \"exclusive_attachments\": {\"test:scope\": {}}}").getAsJsonObject();
        JsonObject other = JsonParser.parseString("{\"ammo\": \"test:w\"}").getAsJsonObject();
        JsonElement odd = JsonParser.parseString("[1, 2]");
        Map<ResourceLocation, JsonElement> files = new HashMap<>(Map.of(id("folded"), folded, id("other"), other, id("odd"), odd));
        Map<ResourceLocation, JsonElement> guns = table.guns(files);
        assertEquals(JsonParser.parseString("{\"ammo\": \"test:x\", \"ammo_amount\": 30, \"exclusive_attachments\": {\"test:scope\": {}}}"), guns.get(id("folded")));
        assertEquals("test:y", folded.get("ammo").getAsString());
        assertSame(other, guns.get(id("other")));
        assertSame(odd, guns.get(id("odd")));
        assertEquals(3, guns.size());
        assertSame(files, Table.NONE.guns(files), "without calibres they are what they were");
    }

    /** The list of ammunition is without the folded. */
    @Test
    void theFoldedAreNotListed() {
        Table table = Table.of(Map.of(id("x"), calibre("x", "y")));
        Map<ResourceLocation, JsonElement> files = Map.of(id("x"), new JsonObject(), id("y"), new JsonObject(), id("w"), new JsonObject());
        assertEquals(Set.of(id("x"), id("w")), table.unfolded(files).keySet());
        assertSame(files, Table.NONE.unfolded(files));
    }
}
