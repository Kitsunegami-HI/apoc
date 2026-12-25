package dev.apoc.trade.commission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import org.junit.jupiter.api.Test;

/** What whoever writes a commission is told of a mistake in it. */
class CommissionReadTest {
    private static final String KILL = "{\"type\": \"kill\", \"entity\": \"minecraft:zombie\"}";

    private static DataResult<Commission> read(HeededOps ops, String rest) {
        return Commission.CODEC.parse(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).createSerializationContext(ops),
                JsonParser.parseString("{\"faction\": \"apoc_trade:farm\", \"title\": \"Test\", " + rest + "}"));
    }

    private static Commission commission(String rest) {
        return read(new HeededOps(), rest).getOrThrow();
    }

    private static void wrong(String says, String rest) {
        String error = read(new HeededOps(), rest).error().map(DataResult.Error::message).orElse("nothing");
        assertTrue(error.contains(says) && !error.contains("too short"), "told: " + error);
    }

    /** With one goal too the reason is told, and not that the list is too short. */
    @Test
    void theMistakeInTheOnlyGoalIsTold() {
        wrong("say where it is done", "\"place\": \"a:b\", \"goals\": [{\"type\": \"inspect\"}]");
        wrong("no such goal: kil", "\"goals\": [{\"type\": \"kil\"}]");
        wrong("No key entity", "\"goals\": [{\"type\": \"kill\"}]");
        wrong("a commission has 1 to 16 goals, not 0", "\"goals\": []");
        wrong("a gun is one of", "\"goals\": [{\"type\": \"gun\", \"gun\": {\"kind\": \"assault_rifle\"}}]");
    }

    @Test
    void whatIsDoneAtTheMerchantsHasNoSpot() {
        for (String goal : List.of("\"type\": \"deliver\", \"ingredient\": {\"item\": \"minecraft:stick\"}", "\"type\": \"gun\", \"gun\": {\"kind\": \"rifle\"}",
                "\"type\": \"advancement\", \"advancement\": \"minecraft:story/root\"")) {
            wrong("not at a spot", "\"place\": \"a:b\", \"goals\": [{" + goal + ", \"at\": \"office\"}]");
        }
    }

    /** Which goal it is, and what is wrong in the only thing of a list. */
    @Test
    void theMistakeItselfIsTold() {
        wrong("\"item\":\"minecraft:wheat\"", "\"goals\": [" + KILL + ", {\"type\": \"deliver\", \"item\": \"minecraft:wheat\"}]");
        wrong("minecraft:diamnod_helmet", "\"goals\": [{\"type\": \"kill\", \"entity\": \"minecraft:zombie\", \"when\": [{\"type\": \"apoc_trade:wearing\", \"items\": [{\"item\": \"minecraft:diamnod_helmet\"}]}]}]");
    }

    /** It would pay again with each draw. */
    @Test
    void anAdvancementComesOnceOutOfAPool() {
        String goals = "\"goals\": [{\"type\": \"advancement\", \"advancement\": \"minecraft:story/root\"}], \"offer\": {\"pool\": \"apoc_trade:daily\"";
        wrong("\"repeat\": false", goals + "}");
        assertTrue(read(new HeededOps(), goals + ", \"repeat\": false}").isSuccess());
    }

    @Test
    void misspeltFieldsAreNamed() {
        HeededOps ops = new HeededOps();
        assertTrue(read(ops, "\"requirse\": [], \"inorder\": true, \"text\": {\"translate\": \"x\", \"colour\": \"red\"}, \"offer\": {\"pool\": \"a:b\", \"wieght\": 2}, \"goals\": "
                + "[{\"type\": \"kill\", \"entity\": \"minecraft:zombie\", \"head_shot\": true, \"distance\": {\"mni\": 5}, \"when\": [{\"type\": \"apoc_trade:time\", \"is\": \"day\", \"si\": 1}]}], "
                + "\"reward\": {\"type\": \"apoc_trade:unlock\", \"id\": \"a:b\"}").isSuccess());
        assertEquals(List.of("colour", "head_shot", "id", "inorder", "mni", "requirse", "si", "wieght"), ops.unheeded());
        ops = new HeededOps();
        read(ops, "\"goals\": [" + KILL + "]").getOrThrow();
        assertEquals(List.of(), ops.unheeded());
    }

    /** Where the line the game puts together would keep something from the player, it has to be written. */
    @Test
    void whatTheGameHasNoWordsForIsNamed() {
        String goal = "\"goals\": [{\"type\": \"kill\", \"entity\": \"minecraft:zombie\", \"when\": [%s]%s}]";
        String night = "{\"type\": \"apoc_trade:time\", \"is\": \"night\"}", trust = "{\"type\": \"apoc_trade:trust\", \"faction\": \"apoc_trade:farm\", \"level\": 2}",
                stick = "{\"type\": \"apoc_trade:holding\", \"item\": {\"item\": \"minecraft:stick\"}}";
        for (String said : List.of(night, stick, "{\"type\": \"apoc:any_of\", \"conditions\": [" + night + ", " + stick + "]}", "{\"type\": \"apoc:region\", \"types\": [\"apoc_raid:city\"]}")) {
            assertEquals(List.of(), CommissionCheck.wordless(commission(goal.formatted(said, ""))), said);
        }
        for (String unsaid : List.of(trust, "{\"type\": \"apoc:any_of\", \"conditions\": [" + night + ", " + trust + "]}", "{\"type\": \"apoc:region\", \"types\": [\"apoc_raid:city\"], \"min_tier\": 3}",
                "{\"type\": \"apoc_trade:wearing\", \"items\": [{\"tag\": \"minecraft:chest_armor\"}]}",
                // "Not at night, holding a stick" is something else.
                "{\"type\": \"apoc:not\", \"condition\": {\"type\": \"apoc:all_of\", \"conditions\": [" + night + ", " + stick + "]}}",
                "{\"type\": \"apoc:any_of\", \"conditions\": [{\"type\": \"apoc:all_of\", \"conditions\": [" + night + ", " + stick + "]}, " + night + "]}")) {
            assertEquals(1, CommissionCheck.wordless(commission(goal.formatted(unsaid, ""))).size(), unsaid);
            assertEquals(List.of(), CommissionCheck.wordless(commission(goal.formatted(unsaid, ", \"text\": \"Said\""))), unsaid);
        }
        assertEquals(1, CommissionCheck.wordless(commission("\"goals\": [{\"type\": \"deliver\", \"ingredient\": [{\"item\": \"minecraft:stick\"}, {\"item\": \"minecraft:bone\"}]}]")).size());
    }
}
