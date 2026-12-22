package dev.apoc.ark.moving;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.apoc.ark.moving.MovingKind.Footing;
import dev.apoc.ark.moving.MovingKind.MovesWith;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The kinds of structures that change place, as apoc-ark's own data files have them, and what a file may leave out. */
class MovingKindTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static DataResult<MovingKind> parse(String json) {
        return MovingKind.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    private static MovingKind shipped(String name) throws IOException {
        try (InputStream in = MovingKindTest.class.getResourceAsStream("/data/apoc_ark/apoc_ark/moving_structure/" + name + ".json")) {
            return MovingKind.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))).getOrThrow();
        }
    }

    /** The shop is apoc-trade's 千両屋, 128 blocks at least from the anchor and from safehouses (the lead, 2026-12-18); it moves with the ark alone, before all others. */
    @Test
    void theStallIsSenryouYa() throws IOException {
        MovingKind stall = shipped("stall");
        assertEquals(List.of(ResourceLocation.parse("apoc_trade:senryou_ya")), stall.templates());
        assertEquals(128, stall.distance());
        assertEquals(MovesWith.ARK, stall.movesWith());
        assertEquals(1, stall.count());
        assertEquals(Optional.of(MovingKinds.KEEPS_SHOP), stall.staysWithout());
        assertTrue(stall.order() < shipped("sniper_nest").order(), "the shop does not come first");
    }

    /** The sniper nest looks for high ground, 128 blocks at least from the anchor and safehouses, and moves as the map is made anew, too. */
    @Test
    void theSniperNestIsOnHighGround() throws IOException {
        MovingKind nest = shipped("sniper_nest");
        assertEquals(List.of(ResourceLocation.parse("apoc_ark:camp/sniper_nest")), nest.templates());
        assertEquals(128, nest.distance());
        assertEquals(96, nest.gap());
        assertEquals(MovesWith.MAP, nest.movesWith());
        assertEquals(ResourceLocation.parse("apoc_ark:sniper_nest_biomes"), nest.highGround().orElseThrow().location());
        assertTrue(nest.staysWithout().isEmpty());
    }

    /** What a file leaves out: one at a time, moving with the map, 128 from the camp, 96 from the others, nobody within 128. */
    @Test
    void whatAFileLeavesOut() {
        MovingKind kind = parse("{\"templates\": [\"a:b\"], \"footing\": \"floating\"}").getOrThrow();
        assertEquals(Footing.FLOATING, kind.footing());
        assertEquals(MovesWith.MAP, kind.movesWith());
        assertEquals(List.of(1, 128, 96, 128, 0), List.of(kind.count(), kind.distance(), kind.gap(), kind.quiet(), kind.depth()));
    }

    /** One that floats has no depth. */
    @Test
    void onlyOneInTheGroundHasADepth() {
        assertTrue(parse("{\"templates\": [\"a:b\"], \"footing\": \"floating\", \"depth\": 3}").isError());
        assertEquals(1, parse("{\"templates\": [\"a:b\"], \"footing\": \"flat\", \"depth\": 1}").getOrThrow().depth());
        assertEquals(3, parse("{\"templates\": [\"a:b\"], \"footing\": \"dug\", \"depth\": 3}").getOrThrow().depth());
    }
}
