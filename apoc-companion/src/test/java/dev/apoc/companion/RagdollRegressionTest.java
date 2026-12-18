package dev.apoc.companion;

import static dev.apoc.companion.ragdoll.Maths.RAD;
import static dev.apoc.companion.ragdoll.Maths.inv;
import static dev.apoc.companion.ragdoll.Maths.len;
import static dev.apoc.companion.ragdoll.Maths.log;
import static dev.apoc.companion.ragdoll.Maths.qmul;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static dev.apoc.companion.ragdoll.Maths.sum;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.apoc.companion.ragdoll.Box;
import dev.apoc.companion.ragdoll.CompanionDoll;
import dev.apoc.companion.ragdoll.Doll;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Seg;
import dev.apoc.companion.ragdoll.Skeleton;
import dev.apoc.companion.ragdoll.TailChain;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The port against the lead's offline results: her test sets rebuilt here (five grounds, four directions, three strengths,
 * two outfits: 120 for the body as V9's {@code verify.js}, 120 for body and tail as V10's {@code tail-test.js}), on her
 * settings and skeleton files as shipped, each number checked against her CSVs ({@code src/test/resources/ragdoll}). The
 * port does her arithmetic in her order, so the numbers are hers to the printed digit: whole ticks exactly, the rest within
 * {@link #TOLERANCE} (half the last printed digit, and a little).
 */
class RagdollRegressionTest {
    static final Path MAIN = Path.of(System.getProperty("apoc.resources"));
    static final Path TEST = MAIN.getParent().getParent().resolve("test/resources");
    static final String[] OUTFITS = {"field", "shop"}, GROUNDS = {"平地", "台阶", "斜坡", "半格台", "箱子边"}, FROM = {"正面", "背后", "左侧", "右侧"};
    static final double[] POWERS = {.8, 2.3, 5};
    /** Her test hits: towards +z (from the front, she faces −z), −z, +x, −x. */
    static final double[][] HITS = {{0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}};
    static final double TOLERANCE = 6e-7, TOLERANCE_7 = 6e-8;

    static JsonElement json(Path path) throws Exception {
        try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(r);
        }
    }

    static RagdollConfig config(String outfit) throws Exception {
        return RagdollConfig.read(json(MAIN.resolve("assets/apoc_companion/ragdoll/senryou_" + outfit + ".json")).getAsJsonObject());
    }

    static Skeleton skeleton(String outfit) throws Exception {
        return Skeleton.read(json(MAIN.resolve("assets/apoc_companion/ragdoll/skeleton/senryou_" + outfit + ".json")));
    }

    /** Her five grounds (model units; she stands at the origin facing −z). */
    static List<Box> scene(int k) {
        List<Box> boxes = new ArrayList<>();
        switch (k) {
            case 0 -> boxes.add(floor(0));
            case 1 -> {
                boxes.add(floor(-32));
                boxes.add(new Box(-130, -32, -130, 130, 0, 10));
                boxes.add(new Box(-130, -32, 10, 130, -16, 26));
            }
            case 2 -> {
                boxes.add(floor(-36));
                for (int i = 0; i < 17; i++) boxes.add(new Box(-130, -36, i * 8 - 68, 130, 4 * (8 - i), i * 8 - 60));
            }
            case 3 -> {
                boxes.add(floor(-16));
                boxes.add(new Box(-130, -16, -130, 8, 0, 130));
            }
            default -> {
                boxes.add(floor(0));
                boxes.add(new Box(-34, 0, 10, -4, 28, 40));
            }
        }
        return boxes;
    }

    private static Box floor(double y) {
        return new Box(-130, y - 40, -130, 130, y, 130);
    }

    /** Her CSV, by its first four columns. */
    static Map<String, String[]> reference(String file) throws Exception {
        List<String> lines = Files.readAllLines(TEST.resolve("ragdoll/" + file), StandardCharsets.UTF_8);
        Map<String, String[]> rows = new HashMap<>();
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) continue;
            String[] cells = line.split(",");
            rows.put(String.join(",", cells[0], cells[1], cells[2], cells[3]), cells);
        }
        return rows;
    }

    static String key(String outfit, int ground, int from, double power) {
        return String.join(",", outfit, GROUNDS[ground], FROM[from], power == 5 ? "5" : Double.toString(power));
    }

    static void near(List<String> misses, String what, double want, double got, double tolerance) {
        if (!(Math.abs(want - got) <= tolerance)) misses.add(String.format(Locale.ROOT, "%s: hers %s, ours %.9f", what, want, got));
    }

    /** V9's {@code verify.js}: each case until asleep (at most 240 ticks), then woken by a hit and by the ground. */
    @Test
    void theBodyMatchesV9() throws Exception {
        Map<String, String[]> hers = reference("body_reference.csv");
        List<String> misses = new ArrayList<>();
        int cases = 0;
        for (String k : OUTFITS) {
            RagdollConfig cfg = config(k);
            Skeleton skeleton = skeleton(k);
            assertEquals(15, cfg.bodies().size());
            assertEquals(14, cfg.joints().size());
            for (double power : POWERS) for (int i = 0; i < 5; i++) for (int h = 0; h < 4; h++) {
                Doll d = Doll.fromRig(skeleton, cfg, scene(i), HITS[h], power);
                double gap = 0, angle = 0, penetration = 0, last = 0, radius = 0;
                do {
                    List<Seg> pose = d.pose();
                    Map<String, Seg> byName = new HashMap<>();
                    for (Seg b : pose) byName.put(b.name, b);
                    last = 0;
                    for (Seg b : pose) {
                        for (double v : b.p) assertTrue(Double.isFinite(v));
                        for (double v : b.q) assertTrue(Double.isFinite(v));
                        if (b.part.parent != null) {
                            Seg a = byName.get(b.part.parent.name);
                            double[] q = qmul(inv(a.q), b.q);
                            angle = Math.max(angle, len(log(qmul(inv(Doll.limited(q, b.name, b.part.joint)), q))) / RAD);
                            gap = Math.max(gap, len(sub(sum(a.p, rot(a.q, b.part.a)), sum(b.p, rot(b.q, b.part.b)))));
                        } else {
                            radius = Math.max(radius, len(sum(b.p, rot(b.q, sub(b.part.segment.anchor(), b.part.segment.c())))) / 32);
                        }
                        last = Math.max(last, Doll.depth(b, d.boxes));
                    }
                    penetration = Math.max(penetration, last);
                    if (d.sleep) break;
                    d.tick();
                } while (d.age < 240);
                String id = key(k, i, h, power);
                assertTrue(d.sleep && radius <= 1.00001 && angle < .00001 && gap < .00001, id + " did not hold together and sleep");
                int t = d.age;
                d.tick();
                assertEquals(t, d.age, id + " worked asleep");
                d.impact(HITS[h], 1);
                assertFalse(d.sleep, id + " slept through a hit");
                d.tick();
                assertEquals(t + 1, d.age, id + " did not work once hit");
                d.sleep = true;
                d.terrain(scene((i + 1) % 5));
                assertFalse(d.sleep, id + " slept through the ground changing");
                String[] row = hers.get(id);
                assertTrue(row != null, "no reference for " + id);
                if (Integer.parseInt(row[4]) != t) misses.add(id + ": asleep at tick " + t + ", hers " + row[4]);
                near(misses, id + " pelvis offset", Double.parseDouble(row[6]), radius, TOLERANCE);
                near(misses, id + " deepest", Double.parseDouble(row[7]), penetration, TOLERANCE);
                near(misses, id + " deepest asleep", Double.parseDouble(row[8]), last, TOLERANCE);
                near(misses, id + " joint gap", Double.parseDouble(row[9]), gap, TOLERANCE);
                near(misses, id + " past a limit", Double.parseDouble(row[10]), angle, TOLERANCE);
                cases++;
            }
        }
        assertEquals(120, cases);
        assertTrue(misses.isEmpty(), misses.size() + " differ from V9:\n" + String.join("\n", misses));
    }

    /** The tail's depth in the ground: the deepest of its bones' cubes, faces or corners (V10's {@code tail-test.js}). */
    static double tailDepth(List<Seg> pose, TailChain tail, List<Box> boxes) {
        double worst = 0;
        for (int i = 0; i < 10; i++) worst = Math.max(worst, tail.depth(i, pose.get(i + 15), boxes));
        return worst;
    }

    /** V10's {@code tail-test.js}: body and tail until both sleep (at most 200 ticks), the tail held in the ground and joined. */
    @Test
    void theTailMatchesV10() throws Exception {
        Map<String, String[]> hers = reference("tail_reference.csv");
        List<String> misses = new ArrayList<>();
        int cases = 0;
        for (String k : OUTFITS) {
            RagdollConfig cfg = config(k);
            Skeleton skeleton = skeleton(k);
            assertEquals(10, skeleton.chain().size());
            for (double power : POWERS) for (int i = 0; i < 5; i++) for (int h = 0; h < 4; h++) {
                CompanionDoll d = new CompanionDoll(Doll.fromRig(skeleton, cfg, scene(i), HITS[h], power), skeleton.chain(), scene(i));
                double peak = 0, gap = 0, slide = 0;
                while (true) {
                    List<Seg> p = d.pose(false);
                    double pen = tailDepth(p, d.tail, d.boxes);
                    slide = Math.max(slide, len(sub(d.tail.base, p.get(15).p)));
                    if (pen > peak) peak = pen;
                    for (Seg b : p) {
                        for (double v : b.p) assertTrue(Double.isFinite(v));
                        for (double v : b.q) assertTrue(Double.isFinite(v));
                    }
                    for (int n = 0; n < 9; n++) {
                        Seg a = p.get(n + 15);
                        double[] axis = rot(a.q, skeleton.chain().get(n).axis());
                        gap = Math.max(gap, len(sub(sum(a.p, axis), p.get(n + 16).p)));
                    }
                    if (d.sleep() || d.age > 200) break;
                    d.tick();
                }
                String id = key(k, i, h, power);
                double fixed = tailDepth(d.pose(true), d.tail, d.boxes), last = tailDepth(d.pose(false), d.tail, d.boxes);
                int t = d.age, b = d.body.age;
                assertTrue(d.sleep() && gap < 1e-6 && peak < .01, id + ": asleep " + d.sleep() + ", gap " + gap + ", deepest " + peak);
                d.tick();
                assertEquals(t, d.age, id + " worked asleep");
                d.impact(HITS[h], 1);
                assertFalse(d.tail.sleep || d.body.sleep, id + " slept through a hit");
                d.tick();
                assertEquals(t + 1, d.age, id + " did not work once hit");
                d.body.sleep = true;
                d.tail.sleep = true;
                d.terrain(scene((i + 1) % 5));
                assertFalse(d.tail.sleep || d.body.sleep, id + " slept through the ground changing");
                String[] row = hers.get(id);
                assertTrue(row != null, "no reference for " + id);
                if (Integer.parseInt(row[4]) != b) misses.add(id + ": body asleep at tick " + b + ", hers " + row[4]);
                if (Integer.parseInt(row[5]) != t) misses.add(id + ": asleep at tick " + t + ", hers " + row[5]);
                near(misses, id + " fixed tail asleep", Double.parseDouble(row[7]), fixed, TOLERANCE_7);
                near(misses, id + " tail asleep", Double.parseDouble(row[8]), last, TOLERANCE_7);
                near(misses, id + " tail deepest", Double.parseDouble(row[9]), peak, TOLERANCE_7);
                near(misses, id + " tail gap", Double.parseDouble(row[10]), gap, TOLERANCE_7);
                near(misses, id + " root slide", Double.parseDouble(row[11]), slide, TOLERANCE_7);
                cases++;
            }
        }
        assertEquals(120, cases);
        assertTrue(misses.isEmpty(), misses.size() + " differ from V10:\n" + String.join("\n", misses));
    }
}
