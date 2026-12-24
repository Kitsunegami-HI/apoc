package dev.apoc.mobs.crow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** The files that come with it: which places have a flock, where a crow sits on a wire. */
class CrowDataTest {
    private static final File DATA = new File(System.getProperty("apoc.resources"), "data/apoc_mobs/apoc_mobs");

    @Test
    void halfTheShrinesAndAThirdOfTheTowns() throws IOException {
        FlockPlaces.Rule shrine = FlockPlaces.Rule.CODEC.parse(JsonOps.INSTANCE, json("crow_flock/mountain_shrine.json")).getOrThrow();
        assertEquals("apoc_land:mountain_shrine", shrine.structures().orElseThrow());
        assertTrue(!shrine.towns() && shrine.chance() == 0.5F && shrine.at().equals(BlockPos.ZERO) && shrine.settings().count() == 40);
        FlockPlaces.Rule town = FlockPlaces.Rule.CODEC.parse(JsonOps.INSTANCE, json("crow_flock/town.json")).getOrThrow();
        assertTrue(town.towns() && town.structures().isEmpty() && Math.abs(town.chance() - 1 / 3F) < 0.01);
    }

    @Test
    void aFileThatSaysNoPlaceIsRefused() {
        assertTrue(rule("{\"count\": 3}").isError());
        assertTrue(rule("{\"towns\": true, \"at\": \"top\"}").isError());
        assertEquals(new BlockPos(1, 2, 3), rule("{\"towns\": true, \"at\": [1, 2, 3]}").getOrThrow().at());
    }

    private static com.mojang.serialization.DataResult<FlockPlaces.Rule> rule(String json) {
        return FlockPlaces.Rule.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    /** The wires hang in one bow over sixteen blocks: a foothold for each of them, none far from the next. */
    @Test
    void theWiresHangInOneBow() throws IOException {
        Footholds wires = Footholds.CODEC.parse(JsonOps.INSTANCE, json("crow_foothold/overhead_wires.json")).getOrThrow();
        List<List<Vec3>> feet = wires.spots().getFirst().feet();
        assertEquals(16, feet.size());
        for (int wire = 0; wire < 4; wire++) for (int n = 0; n < 16; n++) {
            double step = feet.get(n).get(wire).y - feet.get((n + 1) % 16).get(wire).y;
            assertTrue(Math.abs(step) < 5.5, "wire " + wire + " jumps by " + step + " sixteenths at " + n);
        }
    }

    /** Every file of footholds is read, and is of a block they like. */
    @Test
    void everyFootholdIsOfAThingTheyLike() throws IOException {
        String liked = json("../tags/block/crow_perch.json").toString();
        for (File f : new File(DATA, "crow_foothold").listFiles()) {
            Footholds of = Footholds.CODEC.parse(JsonOps.INSTANCE, json("crow_foothold/" + f.getName())).getOrThrow();
            assertTrue(liked.contains("\"" + of.block() + "\"") && !of.spots().isEmpty(), f.getName());
        }
    }

    private static JsonElement json(String path) throws IOException {
        try (Reader r = new FileReader(new File(DATA, path))) {
            return JsonParser.parseReader(r);
        }
    }
}
