package dev.apoc.companion.client.ragdoll;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.apoc.companion.ragdoll.Box;
import dev.apoc.companion.ragdoll.Doll;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Skeleton;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The ground from blocks: whole faces merged, so a floor of blocks is one box and the ragdoll lies on it as on the lead's
 * floor; and how many ragdolls one client runs.
 */
class WorldTerrainTest {
    private static final Path MAIN = Path.of(System.getProperty("apoc.resources"));

    /** A block at x, y, z (block units, solver frame of 32 a block), with a top at {@code top} of the block. */
    private static double[] block(int x, int y, int z, double top) {
        return new double[] {32 * x, 32 * y, 32 * z, 32 * (x + 1), 32 * (y + top), 32 * (z + 1)};
    }

    @Test
    void aFloorOfBlocksIsOneBox() {
        List<double[]> blocks = new ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -2; y <= -1; y++) blocks.add(block(x, y, z, 1));
        List<double[]> merged = WorldTerrain.merge(blocks);
        assertEquals(1, merged.size());
        assertArrayEquals(new double[] {-128, -64, -128, 160, 0, 160}, merged.get(0));
    }

    @Test
    void aStepIsNotMergedAway() {
        List<double[]> blocks = new ArrayList<>();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 0; z++) blocks.add(block(x, -1, z, 1));
            blocks.add(block(x, -1, 1, .5));
        }
        List<double[]> merged = WorldTerrain.merge(blocks);
        assertEquals(2, merged.size(), "the step and the slab");
        assertTrue(merged.stream().anyMatch(b -> b[4] == 0 && b[5] == 32) && merged.stream().anyMatch(b -> b[4] == -16 && b[2] == 32));
    }

    /** On a floor merged from blocks she falls and sleeps as on the lead's own floor (her flat ground, from the front, at 2.3). */
    @Test
    void sheLiesOnBlocksAsOnTheLeadsFloor() throws Exception {
        RagdollConfig cfg;
        Skeleton skeleton;
        try (Reader r = Files.newBufferedReader(MAIN.resolve("assets/apoc_companion/ragdoll/senryou_field.json"), StandardCharsets.UTF_8)) {
            cfg = RagdollConfig.read(JsonParser.parseReader(r).getAsJsonObject());
        }
        try (Reader r = Files.newBufferedReader(MAIN.resolve("assets/apoc_companion/ragdoll/skeleton/senryou_field.json"), StandardCharsets.UTF_8)) {
            skeleton = Skeleton.read(JsonParser.parseReader(r));
        }
        List<double[]> blocks = new ArrayList<>();
        for (int x = -4; x <= 3; x++) for (int z = -4; z <= 3; z++) blocks.add(block(x, -2, z, 1));
        for (int x = -4; x <= 3; x++) for (int z = -4; z <= 3; z++) blocks.add(block(x, -1, z, 1));
        List<Box> floor = new ArrayList<>();
        for (double[] b : WorldTerrain.merge(blocks)) floor.add(new Box(b[0], b[1], b[2], b[3], b[4], b[5]));
        Doll ours = Doll.fromRig(skeleton, cfg, floor, new double[] {0, 0, 1}, 2.3);
        Doll hers = Doll.fromRig(skeleton, cfg, List.of(new Box(-130, -40, -130, 130, 0, 130)), new double[] {0, 0, 1}, 2.3);
        while (!(ours.sleep && hers.sleep) && ours.age < 240) {
            ours.tick();
            hers.tick();
        }
        assertTrue(ours.sleep && hers.sleep);
        assertEquals(hers.age, ours.age, "asleep at another tick");
        for (int i = 0; i < 15; i++) assertArrayEquals(hers.parts.get(i).p, ours.parts.get(i).p, 1e-9);
    }

    /** At most her settings' number at once, within their range of the camera. */
    @Test
    void onlySoManyRunAtOnceAndNotFar() throws Exception {
        RagdollConfig cfg;
        try (Reader r = Files.newBufferedReader(MAIN.resolve("assets/apoc_companion/ragdoll/default.json"), StandardCharsets.UTF_8)) {
            cfg = RagdollConfig.read(JsonParser.parseReader(r).getAsJsonObject());
        }
        assertEquals(8, cfg.maxRagdolls());
        assertEquals(48, cfg.range());
        assertTrue(Ragdolls.room(7, cfg, 47.9 * 47.9));
        assertFalse(Ragdolls.room(8, cfg, 1), "a ninth");
        assertFalse(Ragdolls.room(0, cfg, 48.1 * 48.1), "too far");
    }
}
