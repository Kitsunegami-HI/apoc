import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds what is not closed: puts every look of every block down as it stands in the game (on a floor, against a wall, under a
 * ceiling; alone, in rows, stacks and corners of its own kind, with its other half and all of a big thing's parts) and looks at
 * it from all round along straight rays. The game does not draw a face from behind, so a ray that comes to the back of a face
 * before any front looks in through an opening. Glass is looked through, holes in a texture too: what lies behind them has to
 * be closed as well. A body that must be tight can be given a core ({@code core} in openings.json): a ray that comes that far
 * has gone through a slit, whether it meets a back or not.
 *
 * <p>{@code {"openings": "apoc_facility:*", "out": "C:/.../openings.json"}}; see README.md.
 */
final class Openings {
    /** Square sixteenths of a block that may be open, seen from one side: less nobody sees; and of one with a core. */
    static final double LEAST = 1.5, TIGHT = 0.6;

    /** How high over the floor, in blocks, something is that can still be seen from below. */
    static final double EYE = 0.7;

    private final Preview.Assets assets;
    private final Preview.Baker baker;
    private final JsonObject list;
    private final Map<String, int[]> sizes = new HashMap<>();
    private final Map<String, String> stands = new HashMap<>();
    private final double fine;

    /** Blocks put down together: state and place. */
    private record Setup(String name, List<Object[]> blocks) {}

    private static final class Found {
        String setup = "", stand = "";
        double area, share, inside;
        double[] from;
        double[] at;
        Map<String, Integer> faces = new TreeMap<>();
        int core;
        Preview.Scene scene;
    }

    private Openings(Preview.Assets assets, JsonObject list, Path root, double fine) throws IOException {
        this.assets = assets;
        this.baker = new Preview.Baker(assets);
        this.list = list;
        this.fine = fine;
        // How big the big ones are, and which are put on a wall or under a ceiling, stands where they are made.
        Pattern onWall = Pattern.compile("\\b(?:panel|wallLamp)\\(\"([a-z0-9_]+)\"|\\b(?:loose|container)\\(\"([a-z0-9_]+)\", true|\"([a-z0-9_]+)\",\\s*\\(\\) -> new (?:HorizontalPropBlock|PowerStateBlock)\\([\\w.]+, true");
        Pattern under = Pattern.compile("\"([a-z0-9_]+)\",\\s*\\(\\) -> new \\w+\\([\\w.]*CEILING_PANEL");
        Pattern made = Pattern.compile("\\b(?:big|bigContainer)\\(\"([a-z0-9_]+)\", *(\\d+), *(\\d+), *(\\d+)");
        try (Stream<Path> files = Files.walk(root.resolve("apoc-facility/src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String java = Files.readString(p, StandardCharsets.UTF_8);
                for (Matcher w = onWall.matcher(java); w.find(); ) stands.put(w.group(1) != null ? w.group(1) : w.group(2) != null ? w.group(2) : w.group(3), "wall");
                for (Matcher w = under.matcher(java); w.find(); ) stands.put(w.group(1), "ceiling");
                Matcher m = made.matcher(java);
                while (m.find()) sizes.put("apoc_facility:" + m.group(1), new int[] {Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4))});
            }
        }
        if (list.has("size")) for (Map.Entry<String, JsonElement> e : list.getAsJsonObject("size").entrySet()) sizes.put("apoc_facility:" + Preview.path(e.getKey()), Preview.ints(e.getValue().getAsJsonArray()));
    }

    static void run(Preview.Assets assets, JsonObject job, Path root) throws Exception {
        Path at = job.has("list") ? Path.of(job.get("list").getAsString()) : root.resolve("tools/preview/openings.json");
        JsonObject list = Files.isRegularFile(at) ? JsonParser.parseString(Files.readString(at)).getAsJsonObject() : new JsonObject();
        Openings o = new Openings(assets, list, root, job.has("fine") ? job.get("fine").getAsDouble() : 1);
        long began = System.nanoTime();
        ExecutorService pool = Executors.newFixedThreadPool(job.has("threads") ? job.get("threads").getAsInt() : 6, r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        });
        JsonArray bad = new JsonArray(), meant = new JsonArray(), known = new JsonArray();
        JsonObject within = new JsonObject();                               // what one looks into, onto its own insides: seldom worth a face
        Map<String, Found> open = new LinkedHashMap<>();
        int looks = 0;
        try {
            Map<String, Future<Found>> todo = new LinkedHashMap<>();
            for (String block : Preview.blocks(assets, job.get("openings").getAsString())) {
                // Looks of one shape in other colours are looked at once.
                Map<String, List<Setup>> shapes = new LinkedHashMap<>();
                for (String look : o.looks(block)) {
                    List<Setup> s = o.setups(look);
                    if (shapes.putIfAbsent(o.shape(s), s) == null) todo.put(look, pool.submit(() -> o.look(look, s)));
                }
            }
            looks = todo.size();
            Set<String> unused = new TreeSet<>();
            if (list.has("open") && job.get("openings").getAsString().endsWith(":*")) {
                unused.addAll(list.getAsJsonObject("open").keySet());
                if (list.has("left")) unused.addAll(list.getAsJsonObject("left").keySet());
            }
            for (Map.Entry<String, Future<Found>> e : todo.entrySet()) {
                Found f = e.getValue().get();
                if (f == null) continue;
                if (f.inside >= LEAST * 4) within.addProperty(e.getKey(), Math.round(f.inside * 10) / 10.0);
                boolean tight = find(list, "core", e.getKey()) != null;
                if (f.area < (tight ? TIGHT : LEAST)) continue;
                JsonObject r = new JsonObject();
                r.addProperty("state", e.getKey());
                r.addProperty("open", Math.round(f.area * 10) / 10.0);
                r.addProperty("share", Math.round(f.share * 1000) / 10.0 + "%");
                r.addProperty("as", f.setup + ", " + f.stand);
                r.addProperty("looking", String.format(java.util.Locale.ROOT, "yaw %.0f pitch %.0f", f.from[0], f.from[1]));
                r.addProperty("at", String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", f.at[0] * 16, f.at[1] * 16, f.at[2] * 16));
                if (f.core > 0) r.addProperty("core_seen", f.core);
                JsonArray t = new JsonArray();
                f.faces.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(5).forEach(p -> t.add(p.getKey().replace("apoc_facility:block/", "") + " x" + p.getValue()));
                r.add("inside_of", t);
                String why = find(list, "open", e.getKey());
                if (why != null) {
                    unused.removeIf(k -> matches(k, e.getKey()));
                    r.addProperty("why", why);
                    meant.add(r);
                } else if (left(list, e.getKey()) * 1.1 + .3 >= f.area) {
                    unused.removeIf(k -> matches(k, e.getKey()));
                    known.add(r);
                } else {
                    bad.add(r);
                    open.put(e.getKey(), f);
                }
            }
            for (String k : unused) System.out.println("in the list, but not open: " + k);
        } finally {
            pool.shutdown();
        }
        JsonObject out = new JsonObject();
        out.add("open", bad);
        out.add("meant", meant);
        out.add("left", known);
        out.add("looked_into", within);
        if (job.has("out")) Preview.write(Path.of(job.get("out").getAsString()), out);
        if (job.has("pictures")) pictures(open, Path.of(job.get("pictures").getAsString()));
        for (JsonElement e : bad) {
            JsonObject r = e.getAsJsonObject();
            System.out.println("OPEN " + r.get("state").getAsString() + ": " + r.get("open") + " square sixteenths " + r.get("as") + ", " + r.get("looking") + ", at " + r.get("at") + ", inside of " + r.get("inside_of"));
        }
        System.out.println(looks + " looks, " + bad.size() + " open, " + meant.size() + " open and meant to be, " + known.size() + " small ones left as listed, " + (System.nanoTime() - began) / 1_000_000_000 + " s");
        if (!bad.isEmpty() && !(job.has("report_only") && job.get("report_only").getAsBoolean())) System.exit(1);
    }

    /** Sheets of the openings from where they are widest, as they look and with what is seen from behind in red. */
    private static void pictures(Map<String, Found> open, Path dir) throws IOException {
        List<Map.Entry<String, Found>> all = new ArrayList<>(open.entrySet());
        all.sort((a, b) -> Double.compare(b.getValue().area, a.getValue().area));
        Set<String> had = new TreeSet<>();
        all.removeIf(e -> !had.add(e.getKey().split("\\[")[0]));           // the widest of each block
        int cell = 280, cols = 3, rows = 4;
        for (int page = 0; page * cols * rows < all.size(); page++) {
            BufferedImage out = new BufferedImage(cols * 2 * cell, rows * (cell + 18), BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = out.createGraphics();
            for (int i = 0; i < cols * rows && page * cols * rows + i < all.size(); i++) {
                Map.Entry<String, Found> e = all.get(page * cols * rows + i);
                Found f = e.getValue();
                Preview.View v = new Preview.View();
                v.width = v.height = cell;
                v.ortho = true;
                v.light = false;
                v.yaw = f.from[0];
                v.pitch = f.from[1];
                v.centre = f.at;
                v.scale = cell / (f.area > 40 ? 3.0 : f.area > 8 ? 1.8 : 1.0);
                int x = i % cols * 2 * cell, y = i / cols * (cell + 18);
                g.drawImage(Preview.draw(f.scene, v), x, y, null);
                v.mode = Preview.Mode.HOLES;
                g.drawImage(Preview.draw(f.scene, v), x + cell, y, null);
                g.drawString(Math.round(f.area * 10) / 10.0 + "  " + Preview.path(e.getKey()).replace("facing=north", ""), x + 3, y + cell + 13);
            }
            g.dispose();
            Preview.save(out, dir.resolve(String.format("open_%02d.png", page)).toString());
        }
    }

    /** What a key of the list, a block's name or some of its state too ("x", "x[open=true]", "shop_sign_*"), says of this look. */
    private static String find(JsonObject list, String part, String state) {
        if (list.has(part)) for (Map.Entry<String, JsonElement> e : list.getAsJsonObject(part).entrySet()) if (matches(e.getKey(), state)) return e.getValue().toString();
        return null;
    }

    /** How far a small opening nobody has closed yet may be open, by the list. */
    private static double left(JsonObject list, String state) {
        String much = find(list, "left", state);
        return much == null ? -1 : Double.parseDouble(much);
    }

    private static boolean matches(String key, String state) {
        Preview.Baked k = new Preview.Baked(key), s = new Preview.Baked(state);
        return Pattern.matches(Preview.path(k.name).replace("*", ".*"), Preview.path(s.name)) && k.props.entrySet().stream().allMatch(p -> p.getValue().equals(s.props.get(p.getKey())));
    }

    // -------------------------------------------------------------------------------------------------- which there are

    /** One state for each look of a block, its front to the north if it has one; a big one's parts, a door's halves are one. */
    private List<String> looks(String block) {
        JsonObject bs;
        synchronized (baker) {
            bs = assets.json("assets/" + Preview.space(block) + "/blockstates/" + Preview.path(block) + ".json");
        }
        Map<String, String> byModel = new LinkedHashMap<>();
        if (bs.has("variants")) {
            Set<Integer> parts = parts(bs);
            String first = parts.isEmpty() ? "0" : "" + parts.iterator().next();
            for (String key : bs.getAsJsonObject("variants").keySet()) {
                Preview.Baked b = new Preview.Baked(block + "[" + key + "]");
                if (b.props.containsKey("part") && !b.props.get("part").equals(first) || "upper".equals(b.props.get("half")) || b.props.containsKey("row") && !b.props.get("row").equals("0") && !b.props.get("row").equals("bottom")
                        || b.props.containsKey("col") && !b.props.get("col").equals("0")) continue;
                if (!b.props.getOrDefault("facing", "north").equals("north") && !b.props.get("facing").matches("up|down")) continue;
                byModel.put(key, block + (key.isEmpty() ? "" : "[" + key + "]"));
            }
            return new ArrayList<>(byModel.values());
        }
        // Parts by property: every mix of what they ask for, facing north.
        Map<String, Set<String>> props = new TreeMap<>();
        for (JsonElement p : bs.getAsJsonArray("multipart")) if (p.getAsJsonObject().has("when")) asked(p.getAsJsonObject().getAsJsonObject("when"), props);
        List<String> out = new ArrayList<>(List.of(""));
        for (Map.Entry<String, Set<String>> e : props.entrySet()) {
            Set<String> values = new LinkedHashSet<>(e.getValue());
            if (e.getKey().equals("facing")) values = Set.of("north");
            else if (values.size() == 1) values.add(values.contains("true") ? "false" : values.contains("false") ? "true" : "none");
            else if (values.equals(Set.of("low", "tall"))) values.add("none");
            List<String> more = new ArrayList<>();
            for (String had : out) for (String v : values) more.add(had + (had.isEmpty() ? "" : ",") + e.getKey() + "=" + v);
            out = more;
        }
        if (out.size() > 200) {                                             // enough of them, evenly
            List<String> some = new ArrayList<>();
            for (int i = 0; i < 200; i++) some.add(out.get((int) ((long) i * out.size() / 200)));
            out = some;
        }
        out.replaceAll(s -> block + "[" + s + "]");
        return out;
    }

    /** The numbers of the cells a big thing has, from the first up: a hollow one has not all of its box. */
    private static Set<Integer> parts(JsonObject blockstates) {
        Set<Integer> out = new TreeSet<>();
        Pattern part = Pattern.compile("(?:^|,)part=(\\d+)");
        if (blockstates.has("variants")) for (String key : blockstates.getAsJsonObject("variants").keySet()) for (Matcher m = part.matcher(key); m.find(); ) out.add(Integer.parseInt(m.group(1)));
        return out;
    }

    private static void asked(JsonObject when, Map<String, Set<String>> props) {
        for (String k : List.of("OR", "AND")) if (when.has(k)) {
            for (JsonElement e : when.getAsJsonArray(k)) asked(e.getAsJsonObject(), props);
            return;
        }
        for (Map.Entry<String, JsonElement> e : when.entrySet()) for (String v : e.getValue().getAsString().replace("!", "").split("\\|")) props.computeIfAbsent(e.getKey(), k -> new TreeSet<>()).add(v);
    }

    // --------------------------------------------------------------------------------------------------- how they stand

    private static String with(String state, String key, String value) {
        Preview.Baked b = new Preview.Baked(state);
        b.props.put(key, value);
        StringBuilder sb = new StringBuilder(b.name).append('[');
        b.props.forEach((k, v) -> sb.append(k).append('=').append(v).append(','));
        sb.setCharAt(sb.length() - 1, ']');
        return sb.toString();
    }

    /** The block with what belongs to it: all of a big one's parts, the other half of a door. */
    private List<Object[]> whole(String state) {
        Preview.Baked b = new Preview.Baked(state);
        List<Object[]> out = new ArrayList<>();
        JsonObject bs = assets.json("assets/" + Preview.space(b.name) + "/blockstates/" + Preview.path(b.name) + ".json");
        String keys = bs.has("variants") ? String.join(";", bs.getAsJsonObject("variants").keySet()) : "";
        if (b.props.containsKey("part")) {
            int[] n = sizes.get(b.name);
            if (n == null) throw new IllegalStateException("how big is " + b.name + "? Say it in \"size\" of tools/preview/openings.json");
            for (int part : parts(bs)) out.add(new Object[] {with(state, "part", "" + part), part % n[0], part / n[0] % n[1], part / (n[0] * n[1])});
        } else if ("lower".equals(b.props.get("half"))) {
            out.add(new Object[] {state, 0, 0, 0});
            out.add(new Object[] {with(state, "half", "upper"), 0, 1, 0});
        } else if (b.props.containsKey("row")) {
            for (int c = 0; c < (b.props.containsKey("col") ? 3 : 1); c++) for (int r = 0; r < 3; r++) {
                String s = with(state, "row", keys.contains("row=0") ? "" + r : List.of("bottom", "middle", "top").get(r));
                out.add(new Object[] {b.props.containsKey("col") ? with(s, "col", "" + c) : s, c, r, 0});
            }
        } else out.add(new Object[] {state, 0, 0, 0});
        String more = find(list, "with", state);
        if (more != null) for (JsonElement e : JsonParser.parseString(more).getAsJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            out.add(new Object[] {Preview.full(a.get(0).getAsString()), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()});
        }
        return out;
    }

    /** What is under one of these in a stack, by {@code below} of the list: the same in another state, if it has another one there. */
    private String below(String state) {
        String said = find(list, "below", state);
        if (said == null) return state;
        if (new Preview.Baked(state).props.containsKey("look")) state = with(state, "look", "0");      // of the other state there may be fewer
        for (Map.Entry<String, String> kv : new Preview.Baked("x" + JsonParser.parseString(said).getAsString()).props.entrySet()) state = with(state, kv.getKey(), kv.getValue());
        return state;
    }

    private static final int[][][] ALONG_X = {{{0, 0, 0}, {1, 0, 0}}, {{0, 0, 0}, {1, 0, 0}, {2, 0, 0}}}, ALONG_Y = {{{0, 0, 0}, {0, 1, 0}}, {{0, 0, 0}, {0, 1, 0}, {0, 2, 0}}}, ALONG_Z = {{{0, 0, 0}, {0, 0, 1}}, {{0, 0, 0}, {0, 0, 1}, {0, 0, 2}}},
            XY = {{{0, 0, 0}, {1, 0, 0}, {0, 1, 0}, {1, 1, 0}}, {{0, 0, 0}, {1, 0, 0}, {2, 0, 0}, {1, 1, 0}}}, XZ = {{{0, 0, 0}, {1, 0, 0}, {0, 0, 1}}, {{0, 0, 0}, {1, 0, 0}, {2, 0, 0}, {1, 0, 1}}, {{0, 0, 0}, {1, 0, 0}, {0, 0, 1}, {1, 0, 1}}},
            YZ = {{{0, 0, 0}, {0, 0, 1}, {0, 1, 0}, {0, 1, 1}}};

    private List<Setup> setups(String state) {
        synchronized (baker) {
            return stood(state);
        }
    }

    private List<Setup> stood(String state) {
        List<Object[]> one = whole(state);
        List<Setup> out = new ArrayList<>();
        out.add(new Setup("alone", one));
        Preview.Baked b = baker.bake(state);
        int[] span = {1, 1, 1};
        for (Object[] o : one) for (int i = 0; i < 3; i++) span[i] = Math.max(span[i], (int) o[i + 1] + 1);
        {
            boolean[] axis = new boolean[3];
            int every = 1, by = 0;
            for (Preview.Quad q : b.quads) if (q.when != null) {
                for (int i = 0; i < 6; i++) if (((q.when.need() | q.when.not()) >> i & 1) != 0) axis[i < 2 ? 1 : i < 4 ? 2 : 0] = true;
                if (q.when.every() > 1) {
                    axis[q.when.axis()] = true;
                    every = Math.max(every, q.when.every());
                    by = q.when.axis();
                }
            }
            List<int[][]> shapes = new ArrayList<>();
            if (one.size() > 1) axis[1] = false;                        // tall things do not stand on one another
            if ("attached".equals(stand(state))) axis = new boolean[3];  // as its state says, not as its neighbours stand
            if (axis[0]) shapes.addAll(List.of(ALONG_X));
            if (axis[1]) shapes.addAll(List.of(ALONG_Y));
            if (axis[2]) shapes.addAll(List.of(ALONG_Z));
            if (axis[0] && axis[1]) shapes.addAll(List.of(XY));
            if (axis[0] && axis[2]) shapes.addAll(List.of(XZ));
            if (axis[1] && axis[2]) shapes.addAll(List.of(YZ));
            shapes.add(0, new int[][] {{0, 0, 0}});
            for (int s = 0; s < shapes.size(); s++) for (int from = s == 0 ? 1 : 0; from < every; from++) {
                List<Object[]> blocks = new ArrayList<>();
                for (int[] c : shapes.get(s)) for (Object[] o : one)
                    blocks.add(new Object[] {java.util.Arrays.stream(shapes.get(s)).anyMatch(d -> d[0] == c[0] && d[1] == c[1] + 1 && d[2] == c[2]) ? below((String) o[0]) : o[0], (int) o[1] + c[0] * span[0] + (by == 0 ? from : 0), (int) o[2] + c[1] * span[1] + (by == 1 ? from : 0), (int) o[3] + c[2] * span[2] + (by == 2 ? from : 0)});
                int[] far = shapes.get(s)[shapes.get(s).length - 1];
                out.add(new Setup((s == 0 ? "alone" : shapes.get(s).length + " to " + far[0] + " " + far[1] + " " + far[2]) + (from > 0 ? " from " + from : ""), blocks));
            }
            // One that says itself where it goes on: with its like there. A wall or a fence goes on to its sides; what also says "down", a branch, all six ways.
            boolean six = b.props.containsKey("down");
            List<Object[]> joined = new ArrayList<>(one);
            for (int i = 0; i < 6; i++) {
                String v = b.props.get(Preview.FACES.get(i));
                if (v == null || v.equals("false") || v.equals("none")) continue;
                String next = state;
                if (i < 2 && !six) continue;
                for (String f : Preview.FACES) if (b.props.containsKey(f)) next = with(next, f, f.equals(Preview.FACES.get(i ^ 1)) ? v : !six && f.equals("up") ? "true" : v.equals("true") ? "false" : "none");
                if (six && b.props.containsKey("root")) next = with(next, "root", "none");
                joined.add(new Object[] {next, Preview.DIRS[i][0], Preview.DIRS[i][1], Preview.DIRS[i][2]});
            }
            if (joined.size() > 1) out.set(0, new Setup("joined", joined));
        }
        // Rows of unlike ones, corners: as the list says.
        if (list.has("mixes")) for (Map.Entry<String, JsonElement> of : list.getAsJsonObject("mixes").entrySet()) if (matches(of.getKey(), state)) for (JsonElement e : of.getValue().getAsJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            for (int from = 0; from < 2; from++) {
                List<Object[]> blocks = new ArrayList<>();
                for (JsonElement p : a) {
                    JsonArray c = p.getAsJsonArray();
                    String s = state;
                    for (Map.Entry<String, String> kv : new Preview.Baked("x" + c.get(0).getAsString()).props.entrySet()) s = with(s, kv.getKey(), kv.getValue());
                    blocks.add(new Object[] {c.get(0).getAsString().startsWith("[") ? s : c.get(0).getAsString(), c.get(1).getAsInt() + from, c.get(2).getAsInt(), c.get(3).getAsInt()});
                }
                out.add(new Setup("mix " + a + (from > 0 ? " from 1" : ""), blocks));
            }
        }
        return out;
    }

    // --------------------------------------------------------------------------------------------------------- looking

    /** What of a look the check can tell apart: where its faces are, and what in them is clear. */
    private String shape(List<Setup> setups) {
        StringBuilder sb = new StringBuilder();
        synchronized (baker) {
            for (Object[] o : setups.get(0).blocks) for (Preview.Quad q : baker.bake((String) o[0]).quads) {
                sb.append(java.util.Objects.hash(q.px, q.py, q.pz, q.ux, q.uy, q.uz, q.vx, q.vy, q.vz, q.when, q.blend, q.tex.opaque ? "" : q.tex.id + q.u0 + q.v0 + java.util.Arrays.toString(q.free))).append(' ');
            }
        }
        return sb.toString();
    }

    private Found look(String state, List<Setup> setups) {
        String stand = stand(state);
        Found worst = null;
        for (Setup s : setups) {
            if (s.blocks.stream().anyMatch(o -> cannot((String) o[0]))) continue;
            Found f = shoot(state, s, stand == null ? "floor" : stand);
            if (stand == null && f.area >= LEAST) for (String how : List.of("wall", "ceiling", "floor wall", "floor ceiling")) {
                // Not said how it stands: a hint for the list.
                Found g = shoot(state, s, how);
                if (g.area < LEAST) f.stand += " (closed: " + how + ")";
            }
            f.setup = s.name;
            if (worst != null) f.inside = worst.inside = Math.max(f.inside, worst.inside);
            if (worst == null || f.area > worst.area) worst = f;
        }
        return worst;
    }

    /** A wall without a post goes straight on through its block: other states of it the game does not make. */
    private static boolean cannot(String state) {
        Map<String, String> p = new Preview.Baked(state).props;
        if (!"false".equals(p.get("up")) || !p.getOrDefault("north", "").matches("none|low|tall")) return false;
        boolean x = !p.get("east").equals("none"), z = !p.get("north").equals("none");
        return x == z || !p.get("east").equals(p.get("west")) || !p.get("north").equals(p.get("south"));
    }

    /** What a block is put on: as the list says, or its state, or how it was made. */
    private String stand(String state) {
        String said = find(list, "stands", state);
        if (said != null) return JsonParser.parseString(said).getAsString();
        Preview.Baked b = new Preview.Baked(state);
        String face = b.props.get("face");
        if (face != null) return face;
        if (b.props.containsKey("hinge")) return "floor sides";             // a door is between two walls
        return stands.get(Preview.path(b.name));
    }

    private Found shoot(String state, Setup setup, String stand) {
        Preview.Scene sc;
        double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
        List<double[]> cores = new ArrayList<>();
        synchronized (baker) {
            sc = new Preview.Scene(assets, baker);
            int[] a = {99, 99, 99}, z = {-99, -99, -99};
            for (Object[] o : setup.blocks) {
                int[] c = {(int) o[1], (int) o[2], (int) o[3]};
                sc.put(c[0], c[1], c[2], (String) o[0]);
                for (int i = 0; i < 3; i++) {
                    a[i] = Math.min(a[i], c[i]);
                    z[i] = Math.max(z[i], c[i]);
                }
                String core = find(list, "core", (String) o[0]);
                if (core != null) {
                    double[] k = JsonParser.parseString(core).getAsJsonArray().asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
                    if ("east".equals(new Preview.Baked((String) o[0]).props.get("facing"))) k = new double[] {16 - k[5], k[1], k[0], 16 - k[2], k[4], k[3]};
                    double[] q = new double[6];
                    for (int i = 0; i < 6; i++) q[i] = k[i] / 16 + c[i % 3];
                    cores.add(q);
                }
            }
            for (String how : stand.split(" ")) for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
                // What it stands on, hangs on, hangs from: whole blocks, a good way on.
                switch (how) {
                    case "floor" -> { for (int x = a[0]; x <= z[0]; x++) for (int y = a[2]; y <= z[2]; y++) solid(sc, x + i, a[1] - 1, y + j); }
                    case "ceiling" -> { for (int x = a[0]; x <= z[0]; x++) for (int y = a[2]; y <= z[2]; y++) solid(sc, x + i, z[1] + 1, y + j); }
                    case "wall" -> { for (int x = a[0]; x <= z[0]; x++) for (int y = a[1]; y <= z[1]; y++) solid(sc, x + i, y + j, z[2] + 1); }
                    case "sides" -> { for (int s : new int[] {a[0] - 1, z[0] + 1}) if (i == 0) solid(sc, s, a[1] + Math.max(0, j), a[2]); }
                    case "attached" -> { for (Object[] o : setup.blocks) for (int s = 0; s < 6; s++) if ("true".equals(new Preview.Baked((String) o[0]).props.get(Preview.FACES.get(s))) && i == 0 && j == 0)
                        solid(sc, (int) o[1] + Preview.DIRS[s][0], (int) o[2] + Preview.DIRS[s][1], (int) o[3] + Preview.DIRS[s][2]); }
                    case "front" -> { for (int x = a[0]; x <= z[0]; x++) for (int y = a[1]; y <= z[1]; y++) solid(sc, x + i, y + j, a[2] - 1); }
                    default -> { }                                          // "free"
                }
            }
            sc.freeze(false);
            for (Object[] o : setup.blocks) {
                Preview.Baked b = sc.get((int) o[1], (int) o[2], (int) o[3]);
                if (b != null) for (Preview.Quad q : b.quads) for (int i = 0; i < 3; i++) {
                    lo[i] = Math.min(lo[i], q.lo()[i] + (int) o[i + 1]);
                    hi[i] = Math.max(hi[i], q.hi()[i] + (int) o[i + 1]);
                }
            }
        }
        Found f = new Found();
        f.stand = stand;
        f.scene = sc;
        if (lo[0] > hi[0]) return f;
        double[] c = {(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2};
        double r = Math.sqrt(Preview.sq(hi[0] - lo[0]) + Preview.sq(hi[1] - lo[1]) + Preview.sq(hi[2] - lo[2])) / 2 + .05;
        int dirs = 44, n = (int) Math.min(400, Math.ceil(2 * r * 16 * 2 * fine));
        double grain = Preview.sq(2 * r * 16 / n);
        boolean floor = stand.contains("floor");
        double floorY = setup.blocks.stream().mapToInt(o -> (int) o[2]).min().orElse(0);
        Set<Long> own = new TreeSet<>();
        for (Object[] o : setup.blocks) own.add(Preview.cell((int) o[1], (int) o[2], (int) o[3]));
        List<Face> faces = new ArrayList<>();
        for (int y = sc.y0; y <= sc.y1; y++) for (int z = sc.z0; z <= sc.z1; z++) for (int x = sc.x0; x <= sc.x1; x++) {
            Preview.Baked b = sc.get(x, y, z);
            if (b == null) continue;
            boolean mine = own.contains(Preview.cell(x, y, z));
            for (Preview.Quad q : b.quads) if (!hidden(sc, b, q, x, y, z) && !glass(q)) faces.add(new Face(q, x, y, z, mine, mine && (q.twoSided || twin(b, q))));
        }
        // From each side all rays at once: the nearest face, and the nearest front.
        double[] near = new double[n * n], front = new double[n * n];
        Face[] what = new Face[n * n], shown = new Face[n * n];
        int all = 0, bad = 0;
        for (int k = 0; k < dirs; k++) {
            double y = 1 - 2 * (k + .5) / dirs, m = Math.sqrt(1 - y * y), a = k * 2.399963;
            if (stand.contains("floor") && y < -0.15) continue;
            double[] d = {-m * Math.cos(a), -y, -m * Math.sin(a)}, u = Preview.unit(Preview.cross(d, new double[] {0.01, 1, 0.02})), v = Preview.cross(u, d);
            java.util.Arrays.fill(near, 1e9);
            java.util.Arrays.fill(front, 1e9);
            java.util.Arrays.fill(what, null);
            java.util.Arrays.fill(shown, null);
            for (Face f1 : faces) f1.draw(sc, c, d, u, v, r, n, near, front, what, shown);
            int open = 0, core = 0, inside = 0;
            double[] at = new double[3];
            Map<String, Integer> seen = new TreeMap<>();
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                int e = j * n + i;
                all++;
                double p = ((i + .5) / n * 2 - 1) * r, q = ((j + .5) / n * 2 - 1) * r, t = near[e];
                // Nobody's eye is lower than this: what is near the ground is not seen from below.
                if (floor && d[1] > 0 && what[e] != null && c[1] + v[1] * q + d[1] * t < floorY + EYE) continue;
                double tCore = 1e9;
                for (double[] b : cores) tCore = Math.min(tCore, enter(b, c[0] + u[0] * p + v[0] * q - d[0] * 40, c[1] + u[1] * p + v[1] * q - d[1] * 40, c[2] + u[2] * p + v[2] * q - d[2] * 40, d) - 40);
                if (tCore < 1e8 && tCore < t) {
                    core++;
                    seen.merge("the core", 1, Integer::sum);
                    t = tCore;
                } else if (what[e] == null || !(front[e] > t + 2e-3)) continue;
                else {
                    // Is there anything of it to be seen behind that, or does one see through it?
                    if (cores.isEmpty() && shown[e] != null && shown[e].mine) {
                        inside++;
                        continue;
                    }
                    seen.merge(what[e].q.from, 1, Integer::sum);
                }
                open++;
                for (int w = 0; w < 3; w++) at[w] += c[w] + u[w] * p + v[w] * q + d[w] * t;
            }
            bad += open;
            f.inside = Math.max(f.inside, inside * grain);
            if (open * grain > f.area) {
                f.area = open * grain;
                f.core = core;
                f.from = new double[] {Math.toDegrees(Math.atan2(-d[0], d[2])), Math.toDegrees(Math.asin(-d[1]))};
                f.at = new double[] {at[0] / open, at[1] / open, at[2] / open};
                f.faces = seen;
            }
        }
        f.share = all == 0 ? 0 : (double) bad / all;
        return f;
    }

    /** A face where it stands; {@code both}: it is one side of a sheet, or shows from behind too. */
    private record Face(Preview.Quad q, int x, int y, int z, boolean mine, boolean both) {
        /** Puts it before what lies behind it, for rays along d: over the plane through c, n by n of them, r to each side. */
        void draw(Preview.Scene sc, double[] c, double[] d, double[] u, double[] v, double r, int n, double[] near, double[] front, Face[] what, Face[] shown) {
            double dn = q.nx * d[0] + q.ny * d[1] + q.nz * d[2];
            if (Math.abs(dn) < 1e-6) return;
            boolean back = dn > 0 && !both;
            double px = q.px + x - c[0], py = q.py + y - c[1], pz = q.pz + z - c[2];
            double[] lo = q.lo(), hi = q.hi();
            double i0 = 1e9, i1 = -1e9, j0 = 1e9, j1 = -1e9;
            for (int k = 0; k < 8; k++) {
                double cx = ((k & 1) == 0 ? lo[0] : hi[0]) + x - c[0], cy = ((k & 2) == 0 ? lo[1] : hi[1]) + y - c[1], cz = ((k & 4) == 0 ? lo[2] : hi[2]) + z - c[2];
                double a = cx * u[0] + cy * u[1] + cz * u[2], b = cx * v[0] + cy * v[1] + cz * v[2];
                i0 = Math.min(i0, a); i1 = Math.max(i1, a); j0 = Math.min(j0, b); j1 = Math.max(j1, b);
            }
            double cell = 2 * r / n;
            int a0 = Math.max(0, (int) Math.floor((i0 + r) / cell)), a1 = Math.min(n - 1, (int) Math.ceil((i1 + r) / cell)), b0 = Math.max(0, (int) Math.floor((j0 + r) / cell)), b1 = Math.min(n - 1, (int) Math.ceil((j1 + r) / cell));
            double t0 = (q.nx * px + q.ny * py + q.nz * pz) / dn, tu = -(q.nx * u[0] + q.ny * u[1] + q.nz * u[2]) / dn, tv = -(q.nx * v[0] + q.ny * v[1] + q.nz * v[2]) / dn;
            for (int j = b0; j <= b1; j++) for (int i = a0; i <= a1; i++) {
                double p = (i + .5) * cell - r, o = (j + .5) * cell - r, t = t0 + tu * p + tv * o;
                int e = j * n + i;
                if (t >= near[e] && (back || t >= front[e])) continue;
                double hx = u[0] * p + v[0] * o + d[0] * t - px, hy = u[1] * p + v[1] * o + d[1] * t - py, hz = u[2] * p + v[2] * o + d[2] * t - pz;
                double s = hx * q.ax + hy * q.ay + hz * q.az, w = hx * q.bx + hy * q.by + hz * q.bz;
                if (!q.inside(s, w)) continue;
                if (!q.tex.opaque && (q.wide != 0 ? q.laid(sc, x, y, z, hx + q.px, hy + q.py, hz + q.pz) : q.texel(s, w)) >>> 24 < 26) continue;
                if (t < near[e]) {
                    near[e] = t;
                    what[e] = this;
                }
                if (!back && t < front[e]) {
                    front[e] = t;
                    shown[e] = this;
                }
            }
        }
    }

    private static boolean hidden(Preview.Scene sc, Preview.Baked b, Preview.Quad q, int x, int y, int z) {
        if (q.cull < 0) return false;
        int[] c = Preview.DIRS[q.cull];
        Preview.Baked n = sc.get(x + c[0], y + c[1], z + c[2]);
        return n != null && (n.solid || n.state.equals(b.state) && b.glassy);
    }

    /** One looks through it, and what is behind it has to be closed as well. */
    private static boolean glass(Preview.Quad q) {
        return q.blend && q.wide == 0 && q.texel(.5, .5) >>> 24 < 250;
    }

    /** Whether a face is one side of a sheet drawn on both: another lies in the same place and looks the other way. */
    private static boolean twin(Preview.Baked b, Preview.Quad q) {
        for (double[] at : new double[][] {{.5, .5}, {.2, .3}, {.7, .6}}) {
            if (!q.inside(at[0], at[1])) continue;
            if (!twin(b, q, q.px + q.ux * at[0] + q.vx * at[1], q.py + q.uy * at[0] + q.vy * at[1], q.pz + q.uz * at[0] + q.vz * at[1])) return false;
        }
        return true;
    }

    /** Whether the face met from behind is one side of a sheet drawn on both: its front lies in the same place. */
    static boolean twin(Preview.Scene sc, Preview.Hit hit, double x, double y, double z) {
        int cx = (int) (hit.home >> 42) - 0x100000, cy = (int) (hit.home >> 21 & 0x1FFFFF) - 0x100000, cz = (int) (hit.home & 0x1FFFFF) - 0x100000;
        Preview.Baked b = sc.get(cx, cy, cz);
        return b != null && twin(b, hit.source, x - cx, y - cy, z - cz);
    }

    private static boolean twin(Preview.Baked b, Preview.Quad q, double x, double y, double z) {
        for (Preview.Quad o : b.quads) {
            if (o.nx * q.nx + o.ny * q.ny + o.nz * q.nz > -.98 || Math.abs(o.nx * x + o.ny * y + o.nz * z - o.d) > .05) continue;
            double hx = x - o.px, hy = y - o.py, hz = z - o.pz, s = hx * o.ax + hy * o.ay + hz * o.az, t = hx * o.bx + hy * o.by + hz * o.bz;
            if (o.inside(Math.clamp(s, .001, .999), Math.clamp(t, .001, .999)) && s > -.02 && s < 1.02 && t > -.02 && t < 1.02) return true;
        }
        return false;
    }

    private static void solid(Preview.Scene sc, int x, int y, int z) {
        if (!sc.cells.containsKey(Preview.Scene.key(x, y, z))) sc.put(x, y, z, "minecraft:stone");
    }

    /** How far along the ray the box begins, 1e9 if it is missed. */
    private static double enter(double[] b, double ox, double oy, double oz, double[] d) {
        double[] o = {ox, oy, oz};
        double t0 = 0, t1 = 1e9;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-12) {
                if (o[i] < b[i] || o[i] > b[i + 3]) return 1e9;
                continue;
            }
            double p = (b[i] - o[i]) / d[i], q = (b[i + 3] - o[i]) / d[i];
            t0 = Math.max(t0, Math.min(p, q));
            t1 = Math.min(t1, Math.max(p, q));
        }
        return t0 < t1 ? t0 : 1e9;
    }
}
