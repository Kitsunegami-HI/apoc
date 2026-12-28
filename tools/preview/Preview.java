import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ForkJoinPool;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/**
 * Draws blocks, structures and whole streets from the repository's own models, textures and templates, without opening the
 * game: a ray tracer over the block grid that follows the game's rules for models (parents, blockstates, turned elements,
 * composites, face culling, corner shading). It also looks for faces that flicker (two in one plane) and for holes (a face
 * missing, so that one sees the inside of the far side). See README.md for how a job is written.
 *
 * <p>A preview, not the game: block entities' own renderers are not drawn, and light is a plain flood fill.
 */
public final class Preview {
    static final Gson GSON = new GsonBuilder().create();
    static final int[][] DIRS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    static final List<String> FACES = List.of("down", "up", "north", "south", "west", "east");

    // ------------------------------------------------------------------------------------------------------- resources

    /** Where models, textures, templates and pools are read from: source trees first, then jars, then the game's own. */
    static final class Assets {
        final List<Path> dirs = new ArrayList<>();
        final List<ZipFile> jars = new ArrayList<>();
        final Map<String, Texture> textures = new HashMap<>();
        final Map<String, JsonObject> json = new HashMap<>();

        Assets(List<Path> roots, List<Path> jarFiles) throws IOException {
            for (Path root : roots) {
                if (Files.isDirectory(root.resolve("assets")) || Files.isDirectory(root.resolve("data"))) dirs.add(root);
                try (Stream<Path> mods = Files.list(root)) {
                    mods.map(m -> m.resolve("src/main/resources")).filter(Files::isDirectory).sorted().forEach(dirs::add);
                }
            }
            for (Path jar : jarFiles) jars.add(new ZipFile(jar.toFile()));
        }

        byte[] read(String path) {
            try {
                for (Path dir : dirs) {
                    Path p = dir.resolve(path);
                    if (Files.isRegularFile(p)) return Files.readAllBytes(p);
                }
                for (ZipFile jar : jars) {
                    ZipEntry e = jar.getEntry(path);
                    if (e != null) try (InputStream in = jar.getInputStream(e)) {
                        return in.readAllBytes();
                    }
                }
            } catch (IOException e) {
                throw new IllegalStateException(path, e);
            }
            return null;
        }

        JsonObject json(String path) {
            return json.computeIfAbsent(path, p -> {
                byte[] b = read(p);
                return b == null ? new JsonObject() : JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
            });
        }

        /** Every file under {@code prefix} (say {@code assets/apoc_facility/blockstates/}), by its path. */
        Set<String> list(String prefix) {
            Set<String> out = new TreeSet<>();
            for (Path dir : dirs) {
                Path p = dir.resolve(prefix);
                if (!Files.isDirectory(p)) continue;
                try (Stream<Path> files = Files.walk(p)) {
                    files.filter(Files::isRegularFile).forEach(f -> out.add(dir.relativize(f).toString().replace('\\', '/')));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            for (ZipFile jar : jars) jar.stream().map(ZipEntry::getName).filter(n -> n.startsWith(prefix) && !n.endsWith("/")).forEach(out::add);
            return out;
        }

        Texture texture(String id) {
            return textures.computeIfAbsent(id, k -> {
                byte[] b = read("assets/" + space(k) + "/textures/" + path(k) + ".png");
                if (b == null) return Texture.missing(k);
                try {
                    BufferedImage im = ImageIO.read(new ByteArrayInputStream(b));
                    boolean animated = read("assets/" + space(k) + "/textures/" + path(k) + ".png.mcmeta") != null;
                    int h = animated && im.getHeight() > im.getWidth() ? im.getWidth() : im.getHeight();
                    return new Texture(k, im.getWidth(), h, im.getRGB(0, 0, im.getWidth(), h, null, 0, im.getWidth()));
                } catch (IOException e) {
                    throw new IllegalStateException(k, e);
                }
            });
        }
    }

    static String space(String id) {
        int c = id.indexOf(':');
        return c < 0 ? "minecraft" : id.substring(0, c);
    }

    static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    static String full(String id) {
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    static final class Texture {
        final String id;
        final int w, h;
        final int[] argb;
        final boolean opaque;

        Texture(String id, int w, int h, int[] argb) {
            this.id = id;
            this.w = w;
            this.h = h;
            this.argb = argb;
            boolean all = true;
            for (int c : argb) if ((c >>> 24) < 250) {
                all = false;
                break;
            }
            this.opaque = all;
        }

        static Texture missing(String id) {
            int[] px = new int[256];
            for (int i = 0; i < 256; i++) px[i] = ((i % 16 < 8) ^ (i / 16 < 8)) ? 0xFFF800F8 : 0xFF000000;
            Texture t = new Texture(id, 16, 16, px);
            MISSING.add(id);
            return t;
        }

        int at(double u, double v) {
            int x = Math.min(w - 1, Math.max(0, (int) (u * w))), y = Math.min(h - 1, Math.max(0, (int) (v * h)));
            return argb[y * w + x];
        }
    }

    static final Set<String> MISSING = Collections.synchronizedSet(new TreeSet<>());

    // ---------------------------------------------------------------------------------------------------------- models

    /** A textured parallelogram: the texture's top left lands on p, its width runs along u and its height along v. */
    static final class Quad {
        double px, py, pz, ux, uy, uz, vx, vy, vz, nx, ny, nz, d;
        double ax, ay, az, bx, by, bz;                                   // the dual basis: s = (h - p).a, t = (h - p).b
        Texture tex;
        double u0, v0, u1, v1;
        int rot, tint = -1, cull = -1, lit;
        boolean shade = true, ao = true, blend, twoSided;
        double[] poly;                                                   // a face that is no parallelogram: its corners in (s, t)
        double[] free;                                                   // a free face's texture: its corner, and how u and v go along s and t
        int wide, high;                                                  // a sheet laid over the world, so many blocks; wide < 0: joined pictures
        When when;                                                       // a part that shows only beside some neighbours
        Quad source;                                                     // of a copy moved into the scene: the face it is of, and its block
        long home;
        String from = "";

        Quad copy() {
            Quad q = new Quad();
            q.px = px; q.py = py; q.pz = pz; q.ux = ux; q.uy = uy; q.uz = uz; q.vx = vx; q.vy = vy; q.vz = vz;
            q.tex = tex; q.u0 = u0; q.v0 = v0; q.u1 = u1; q.v1 = v1; q.rot = rot; q.tint = tint; q.cull = cull; q.lit = lit;
            q.shade = shade; q.ao = ao; q.blend = blend; q.twoSided = twoSided; q.poly = poly; q.free = free; q.wide = wide; q.high = high; q.when = when; q.from = from;
            return q;
        }

        /** Works out the normal and the dual basis once the corners are where they belong. */
        Quad done() {
            nx = vy * uz - vz * uy;
            ny = vz * ux - vx * uz;
            nz = vx * uy - vy * ux;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-12) return null;
            nx /= len; ny /= len; nz /= len;
            d = nx * px + ny * py + nz * pz;
            double uu = ux * ux + uy * uy + uz * uz, vv = vx * vx + vy * vy + vz * vz, uv = ux * vx + uy * vy + uz * vz;
            double det = uu * vv - uv * uv;
            ax = (vv * ux - uv * vx) / det; ay = (vv * uy - uv * vy) / det; az = (vv * uz - uv * vz) / det;
            bx = (uu * vx - uv * ux) / det; by = (uu * vy - uv * uy) / det; bz = (uu * vz - uv * uz) / det;
            return this;
        }

        int texel(double s, double t) {
            if (free != null) return tex.at((free[0] + s * free[2] + t * free[4]) / 16, (free[1] + s * free[3] + t * free[5]) / 16);
            double a, b;
            switch (rot) {
                case 90 -> { a = t; b = 1 - s; }
                case 180 -> { a = 1 - s; b = 1 - t; }
                case 270 -> { a = 1 - t; b = s; }
                default -> { a = s; b = t; }
            }
            return tex.at((u0 + a * (u1 - u0)) / 16, (v0 + b * (v1 - v0)) / 16);
        }

        /** The texel of a sheet laid over the world, where the ray met the face: (hx, hy, hz) in the block at (x, y, z). */
        int laid(Scene sc, int x, int y, int z, double hx, double hy, double hz) {
            double ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
            double a, b;
            int side;                                                    // as FACES
            if (ay >= ax && ay >= az) { side = ny > 0 ? 1 : 0; a = hx; b = ny > 0 ? hz : 1 - hz; }
            else if (az >= ax) { side = nz > 0 ? 3 : 2; a = nz > 0 ? hx : 1 - hx; b = 1 - hy; }
            else { side = nx > 0 ? 5 : 4; a = nx > 0 ? 1 - hz : hz; b = 1 - hy; }
            a = Math.min(.9999, Math.max(0, a));
            b = Math.min(.9999, Math.max(0, b));
            if (wide < 0) {
                int n = sc == null ? 0 : sc.joined(x, y, z, side);
                return tex.at((n % 4 + a) / 4, (n / 4 + b) / 4);
            }
            int column = side == 2 ? -1 - x : side == 4 ? z : side == 5 ? -1 - z : x, row = side == 1 ? z : side == 0 ? -1 - z : -1 - y;
            return tex.at((Math.floorMod(column, wide) + a) / wide, (Math.floorMod(row, high) + b) / high);
        }

        boolean inside(double s, double t) {
            if (poly == null) return s >= 0 && s <= 1 && t >= 0 && t <= 1;
            boolean in = false;
            for (int i = 0, j = poly.length - 2; i < poly.length; j = i, i += 2)
                if (poly[i + 1] > t != poly[j + 1] > t && s < (poly[j] - poly[i]) * (t - poly[i + 1]) / (poly[j + 1] - poly[i + 1]) + poly[i]) in = !in;
            return in;
        }

        double[] lo() {
            if (poly != null) return bound(false);
            return new double[] {px + Math.min(0, ux) + Math.min(0, vx), py + Math.min(0, uy) + Math.min(0, vy), pz + Math.min(0, uz) + Math.min(0, vz)};
        }

        double[] hi() {
            if (poly != null) return bound(true);
            return new double[] {px + Math.max(0, ux) + Math.max(0, vx), py + Math.max(0, uy) + Math.max(0, vy), pz + Math.max(0, uz) + Math.max(0, vz)};
        }

        private double[] bound(boolean most) {
            double[] out = null;
            for (int i = 0; i < poly.length; i += 2) {
                double[] c = {px + ux * poly[i] + vx * poly[i + 1], py + uy * poly[i] + vy * poly[i + 1], pz + uz * poly[i] + vz * poly[i + 1]};
                if (out == null) out = c;
                else for (int k = 0; k < 3; k++) out[k] = most ? Math.max(out[k], c[k]) : Math.min(out[k], c[k]);
            }
            return out;
        }

        Quad moved(double x, double y, double z) {
            Quad q = copy();
            q.px += x; q.py += y; q.pz += z;
            q.source = this;
            q.home = cell((int) x, (int) y, (int) z);
            return q.done();
        }
    }

    static long cell(int x, int y, int z) {
        return (long) (x + 0x100000) << 42 | (long) (y + 0x100000) << 21 | (z + 0x100000);
    }

    /**
     * When a part of an {@code apoc_fx:kit} model shows: with the same block on each side in {@code need} and not on those in
     * {@code not} (a bit a side, as FACES), every {@code every}th block along an axis (0 x, 1 y, 2 z).
     */
    record When(int need, int not, int axis, int every, int offset) {
        boolean shows(int joins, int x, int y, int z) {
            return (joins & need) == need && (joins & not) == 0 && (every < 2 || Math.floorMod(axis == 0 ? x : axis == 1 ? y : z, every) == offset);
        }

        /** Whether two parts can show at once. */
        static boolean meet(When a, When b) {
            return a == null || b == null || (a.need & b.not) == 0 && (b.need & a.not) == 0
                    && (a.every < 2 || b.every != a.every || a.axis != b.axis || a.offset == b.offset);
        }

        static When read(JsonObject part, int x, int y) {
            int need = 0, not = 0, axis = 0, every = 0, offset = 0;
            if (part.has("when")) for (Map.Entry<String, JsonElement> e : part.getAsJsonObject("when").entrySet()) {
                int side = 1 << turn(FACES.indexOf(e.getKey()), x, y);
                if (e.getValue().getAsBoolean()) need |= side;
                else not |= side;
            }
            if (part.has("every")) {
                JsonArray a = part.getAsJsonArray("every");
                axis = turn(new int[] {5, 1, 3}["xyz".indexOf(a.get(0).getAsString())], x, y);
                axis = axis >= 4 ? 0 : axis >= 2 ? 2 : 1;
                every = a.get(1).getAsInt();
                offset = a.size() > 2 ? a.get(2).getAsInt() : 0;
            }
            return new When(need, not, axis, every, offset);
        }

        /** Where a blockstate's x and y turn a side to. */
        static int turn(int side, int x, int y) {
            double[] p = about('x', -x, DIRS[side][0], DIRS[side][1], DIRS[side][2]);
            p = about('y', -y, p[0], p[1], p[2]);
            for (int i = 0; i < 6; i++) if (Math.abs(p[0] - DIRS[i][0]) + Math.abs(p[1] - DIRS[i][1]) + Math.abs(p[2] - DIRS[i][2]) < 0.1) return i;
            return side;
        }
    }

    interface Turn {
        double[] apply(double x, double y, double z);
    }

    static Quad turned(Quad q, Turn m) {
        double[] p = m.apply(q.px, q.py, q.pz), pu = m.apply(q.px + q.ux, q.py + q.uy, q.pz + q.uz), pv = m.apply(q.px + q.vx, q.py + q.vy, q.pz + q.vz);
        Quad r = q.copy();
        r.px = p[0]; r.py = p[1]; r.pz = p[2];
        r.ux = pu[0] - p[0]; r.uy = pu[1] - p[1]; r.uz = pu[2] - p[2];
        r.vx = pv[0] - p[0]; r.vy = pv[1] - p[1]; r.vz = pv[2] - p[2];
        return r;
    }

    static double[] about(char axis, double deg, double x, double y, double z) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
        return switch (axis) {
            case 'x' -> new double[] {x, y * c - z * s, y * s + z * c};
            case 'y' -> new double[] {x * c + z * s, y, -x * s + z * c};
            default -> new double[] {x * c - y * s, x * s + y * c, z};
        };
    }

    /** A state's model as the game would bake it, in blocks from the cell's corner. */
    static final class Baked {
        boolean empty;                  // its model says it has nothing to show (elements: [])
        final String state;
        final String name;
        final Map<String, String> props;
        final List<Quad> quads = new ArrayList<>();
        boolean solid;                                                      // hides what is behind it: a whole opaque cube
        boolean air, glassy, fluid;
        int glow;
        double[] lo = {0, 0, 0}, hi = {1, 1, 1};
        List<String> models = new ArrayList<>();
        List<String> alike = List.of();                                     // properties a neighbour must share to be the same block going on
        final Map<Integer, Quad[]> spill = new HashMap<>();                 // the quads that reach into the cell at an offset

        Baked(String state) {
            this.state = state;
            int b = state.indexOf('[');
            this.name = full(b < 0 ? state : state.substring(0, b));
            this.props = new TreeMap<>();
            if (b >= 0) for (String kv : state.substring(b + 1, state.length() - 1).split(",")) {
                if (kv.isBlank()) continue;
                String[] two = kv.trim().split("=", 2);
                props.put(two[0], two[1]);
            }
        }

        void finish() {
            quads.removeIf(q -> q.done() == null);
            boolean[] side = new boolean[6];
            for (Quad q : quads) {
                double[] l = q.lo(), h = q.hi();
                for (int i = 0; i < 3; i++) {
                    lo[i] = Math.min(lo[i], l[i]);
                    hi[i] = Math.max(hi[i], h[i]);
                }
                if (q.cull >= 0 && q.tex.opaque && !q.blend) {
                    int[] d = DIRS[q.cull];
                    double area = Math.abs(d[0]) > 0 ? (h[1] - l[1]) * (h[2] - l[2]) : Math.abs(d[1]) > 0 ? (h[0] - l[0]) * (h[2] - l[2]) : (h[0] - l[0]) * (h[1] - l[1]);
                    if (area > 0.999) side[q.cull] = true;
                }
                if (q.lit > glow) glow = q.lit;
            }
            solid = side[0] && side[1] && side[2] && side[3] && side[4] && side[5];
        }

        private final Map<BitSet, Baked> shown = new HashMap<>();

        /** The block with the parts that show where it stands. */
        synchronized Baked at(int joins, int x, int y, int z) {
            BitSet on = new BitSet();
            boolean any = false;
            for (int i = 0; i < quads.size(); i++) {
                When c = quads.get(i).when;
                any |= c != null;
                if (c == null || c.shows(joins, x, y, z)) on.set(i);
            }
            if (!any) return this;
            return shown.computeIfAbsent(on, k -> {
                Baked b = new Baked(state);
                for (int i = on.nextSetBit(0); i >= 0; i = on.nextSetBit(i + 1)) b.quads.add(quads.get(i));
                b.glassy = glassy; b.fluid = fluid; b.models = models; b.alike = alike;
                b.finish();
                b.glow = glow;
                return b;
            });
        }
    }

    static final class Baker {
        final Assets assets;
        final Map<String, Baked> cache = new HashMap<>();

        Baker(Assets assets) {
            this.assets = assets;
        }

        synchronized Baked bake(String state) {
            Baked had = cache.get(state);
            if (had != null) return had;
            Baked b = new Baked(state);
            String n = path(b.name);
            b.air = Set.of("air", "cave_air", "void_air", "structure_void", "light", "barrier", "jigsaw", "structure_block", "moving_piston").contains(n) && space(b.name).equals("minecraft");
            if (!b.air) {
                if (b.name.equals("minecraft:water") || b.name.equals("minecraft:lava")) fluid(b);
                else read(b);
                b.glassy = n.contains("glass") || n.contains("ice");
            }
            b.finish();
            b.glow = Math.max(b.glow, glow(b));
            cache.put(state, b);
            return b;
        }

        static int glow(Baked b) {
            String n = path(b.name);
            if ("false".equals(b.props.get("lit"))) return 0;
            if (n.equals("light")) return Integer.parseInt(b.props.getOrDefault("level", "15"));
            if (n.endsWith("lantern") || n.equals("glowstone") || n.equals("shroomlight") || n.contains("froglight") || n.equals("lava") || n.equals("campfire")) return 15;
            if (n.contains("torch") && !n.contains("redstone")) return 14;
            if (n.equals("end_rod") || n.equals("sea_pickle")) return 13;
            if ("true".equals(b.props.get("lit"))) return 13;
            if (n.equals("glow_lichen") || n.equals("redstone_torch")) return 7;
            return 0;
        }

        void fluid(Baked b) {
            b.fluid = true;
            JsonObject el = JsonParser.parseString("{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#f\",\"cullface\":\"up\"},\"down\":{\"texture\":\"#f\",\"cullface\":\"down\"},"
                    + "\"north\":{\"texture\":\"#f\",\"cullface\":\"north\"},\"south\":{\"texture\":\"#f\",\"cullface\":\"south\"},\"west\":{\"texture\":\"#f\",\"cullface\":\"west\"},\"east\":{\"texture\":\"#f\",\"cullface\":\"east\"}}}").getAsJsonObject();
            boolean water = b.name.endsWith("water");
            int level = Integer.parseInt(b.props.getOrDefault("level", "0"));
            el.getAsJsonArray("to").set(1, GSON.toJsonTree(level == 0 ? 14.2 : level >= 8 ? 16 : Math.max(2, 14 - level * 2)));
            Map<String, String> tex = Map.of("f", water ? "minecraft:block/water_still" : "minecraft:block/lava_still");
            element(b, el, tex, water ? "minecraft:translucent" : "", true, null, 0, 0, false, "fluid");
            for (Quad q : b.quads) {
                if (water) q.tint = 0;
                else q.lit = 15;
            }
        }

        void read(Baked b) {
            JsonObject bs = assets.json("assets/" + space(b.name) + "/blockstates/" + path(b.name) + ".json");
            if (bs.has("variants")) {
                JsonElement best = null;
                int bestScore = -1;
                for (Map.Entry<String, JsonElement> e : bs.getAsJsonObject("variants").entrySet()) {
                    int score = matches(e.getKey(), b.props);
                    if (score > bestScore) {
                        bestScore = score;
                        best = e.getValue();
                    }
                }
                if (best != null) variant(b, best);
            } else if (bs.has("multipart")) {
                for (JsonElement part : bs.getAsJsonArray("multipart")) {
                    JsonObject o = part.getAsJsonObject();
                    if (!o.has("when") || when(o.getAsJsonObject("when"), b.props)) variant(b, o.get("apply"));
                }
            } else {
                if (!shape(b)) box(b, "minecraft:block/pink_wool", "[0,0,0]", "[16,16,16]");
                MISSING.add("blockstate " + b.name);
            }
            if (b.quads.isEmpty() && !b.models.isEmpty() && !b.empty) {
                // Nothing in the model: the game draws it from a block entity (a chest, a bed, a sign). Stand in for it.
                String particle = particle(b.models.get(0));
                if (particle != null) box(b, particle);
            }
        }

        /** One of ours that is not drawn yet, as the boxes one will bump into (its shape file), in plain grey; false if it has none. */
        private boolean shape(Baked b) {
            JsonObject file = assets.json("assets/" + space(b.name) + "/shapes/" + path(b.name) + ".json");
            if (file.size() == 0) return false;
            JsonArray boxes = null;
            int said = -1;
            for (Map.Entry<String, JsonElement> e : file.entrySet()) {
                if (e.getKey().equals("size") || e.getKey().equals("cells")) continue;
                Map<String, String> when = new Baked("x[" + e.getKey() + "]").props;
                when.remove("");
                if (when.size() <= said || !when.entrySet().stream().allMatch(w -> w.getValue().equals(b.props.get(w.getKey())))) continue;
                said = when.size();
                boxes = e.getValue().getAsJsonArray();
            }
            if (boxes == null) return false;
            double[] at = new double[3];
            if (b.props.containsKey("part") && file.has("size")) {
                int[] size = ints(file.getAsJsonArray("size"));
                int part = Integer.parseInt(b.props.get("part"));
                at = new double[] {16 * (part % size[0]), 16 * (part / size[0] % size[1]), 16 * (part / (size[0] * size[1]))};
            }
            int turn = 90 * Math.max(0, RING.indexOf(b.props.getOrDefault("facing", "north")));
            for (JsonElement e : boxes) {
                double[] v = e.getAsJsonArray().asList().stream().mapToDouble(JsonElement::getAsDouble).toArray(), lo = new double[3], hi = new double[3];
                boolean in = true;
                for (int i = 0; i < 3; i++) {
                    lo[i] = Math.max(0, v[i] - at[i]);
                    hi[i] = Math.min(16, v[i + 3] - at[i]);
                    in &= lo[i] < hi[i];
                }
                if (!in) continue;
                JsonObject el = JsonParser.parseString("{\"faces\":{\"up\":{\"texture\":\"#f\"},\"down\":{\"texture\":\"#f\"},\"north\":{\"texture\":\"#f\"},\"south\":{\"texture\":\"#f\"},\"west\":{\"texture\":\"#f\"},\"east\":{\"texture\":\"#f\"}}}").getAsJsonObject();
                el.add("from", GSON.toJsonTree(lo));
                el.add("to", GSON.toJsonTree(hi));
                element(b, el, Map.of("f", "minecraft:block/light_gray_concrete"), "", true, null, 0, turn, false, "shape");
            }
            if (b.quads.isEmpty()) b.empty = true;
            return true;
        }

        void box(Baked b, String texture) {
            box(b, texture, "[2,0,2]", "[14,12,14]");
        }

        private void box(Baked b, String texture, String from, String to) {
            JsonObject el = JsonParser.parseString("{\"from\":" + from + ",\"to\":" + to + ",\"faces\":{\"up\":{\"texture\":\"#f\"},\"down\":{\"texture\":\"#f\"},\"north\":{\"texture\":\"#f\"},\"south\":{\"texture\":\"#f\"},\"west\":{\"texture\":\"#f\"},\"east\":{\"texture\":\"#f\"}}}").getAsJsonObject();
            element(b, el, Map.of("f", texture), "", true, null, 0, 0, false, "stand-in");
        }

        static int matches(String key, Map<String, String> props) {
            int score = 0;
            if (key.isEmpty() || key.equals("normal")) return 0;
            for (String kv : key.split(",")) {
                String[] two = kv.split("=", 2);
                String has = props.get(two[0]);
                if (has == null) {
                    if (DEFAULTS.contains(two[1])) score++;
                    continue;
                }
                if (!has.equals(two[1])) return -1;
                score += 10;
            }
            return score;
        }

        static final Set<String> DEFAULTS = Set.of("false", "none", "0", "north", "lower", "bottom", "straight", "left", "low", "y", "intact", "floor");

        static boolean when(JsonObject w, Map<String, String> props) {
            if (w.has("OR")) {
                for (JsonElement e : w.getAsJsonArray("OR")) if (when(e.getAsJsonObject(), props)) return true;
                return false;
            }
            if (w.has("AND")) {
                for (JsonElement e : w.getAsJsonArray("AND")) if (!when(e.getAsJsonObject(), props)) return false;
                return true;
            }
            for (Map.Entry<String, JsonElement> e : w.entrySet()) {
                String want = e.getValue().getAsString();
                boolean not = want.startsWith("!");
                if (not) want = want.substring(1);
                String has = props.get(e.getKey());
                boolean ok = false;
                for (String one : want.split("\\|")) ok |= has == null ? DEFAULTS.contains(one) : one.equals(has);
                if (ok == not) return false;
            }
            return true;
        }

        void variant(Baked b, JsonElement v) {
            JsonObject o = v.isJsonArray() ? v.getAsJsonArray().get(0).getAsJsonObject() : v.getAsJsonObject();
            String model = o.get("model").getAsString();
            b.models.add(full(model));
            model(b, model, Map.of(), "", null, o.has("x") ? o.get("x").getAsInt() : 0, o.has("y") ? o.get("y").getAsInt() : 0,
                    o.has("uvlock") && o.get("uvlock").getAsBoolean(), 0);
        }

        String particle(String model) {
            for (String m = model; m != null; ) {
                JsonObject o = assets.json("assets/" + space(m) + "/models/" + path(m) + ".json");
                if (o.has("textures") && o.getAsJsonObject("textures").has("particle")) {
                    String t = o.getAsJsonObject("textures").get("particle").getAsString();
                    return t.startsWith("#") ? null : full(t);
                }
                m = o.has("parent") ? o.get("parent").getAsString() : null;
            }
            return null;
        }

        void model(Baked b, String id, Map<String, String> over, String renderType, Turn part, int x, int y, boolean uvlock, int depth) {
            JsonObject o = assets.json("assets/" + space(id) + "/models/" + path(id) + ".json");
            if (o.size() == 0) {
                MISSING.add("model " + id);
                return;
            }
            resolve(b, o, new HashMap<>(over), renderType, part, x, y, uvlock, id, depth);
        }

        /** Reads a model and its parents: textures from the child win, elements come from the first that has any. */
        void resolve(Baked b, JsonObject top, Map<String, String> tex, String renderType, Turn part, int x, int y, boolean uvlock, String id, int depth) {
            JsonArray elements = null, free = null, parts = null;
            JsonObject children = null, sheets = null;
            Boolean ao = null;
            for (JsonObject o = top; o != null; ) {
                if (o.has("textures")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("textures").entrySet()) tex.putIfAbsent(e.getKey(), e.getValue().getAsString());
                if (renderType.isEmpty() && o.has("render_type")) renderType = o.get("render_type").getAsString();
                if (ao == null && o.has("ambientocclusion")) ao = o.get("ambientocclusion").getAsBoolean();
                boolean kit = o.has("loader") && o.get("loader").getAsString().equals("apoc_fx:kit");
                if (kit && o.has("alike")) b.alike = o.getAsJsonArray("alike").asList().stream().map(JsonElement::getAsString).toList();
                if (elements == null && free == null && parts == null) {
                    if (kit && o.has("quads")) free = o.getAsJsonArray("quads");
                    if (kit && o.has("parts")) parts = o.getAsJsonArray("parts");
                    if (kit && o.has("sheets")) sheets = o.getAsJsonObject("sheets");
                    if (o.has("elements")) elements = o.getAsJsonArray("elements");
                }
                if (children == null && o.has("children") && o.has("loader") && o.get("loader").getAsString().equals("neoforge:composite")) children = o.getAsJsonObject("children");
                if (o.has("transform")) {
                    Turn t = transform(o.getAsJsonObject("transform")), before = part;
                    part = before == null ? t : (px, py, pz) -> {
                        double[] q = t.apply(px, py, pz);
                        return before.apply(q[0], q[1], q[2]);
                    };
                }
                String parent = o.has("parent") ? o.get("parent").getAsString() : null;
                o = parent == null || path(parent).startsWith("builtin/") ? null : assets.json("assets/" + space(parent) + "/models/" + path(parent) + ".json");
            }
            if (children != null) {
                for (Map.Entry<String, JsonElement> e : children.entrySet()) resolve(b, e.getValue().getAsJsonObject(), new HashMap<>(tex), renderType, part, x, y, uvlock, id + "#" + e.getKey(), depth + 1);
                return;
            }
            int k = 0, first = b.quads.size();
            if (elements != null && elements.isEmpty() && free == null && parts == null) b.empty = true;
            if (elements != null) for (JsonElement el : elements) element(b, el.getAsJsonObject(), tex, renderType, ao == null || ao, part, x, y, uvlock, id + "/" + k++);
            k = 0;
            if (free != null) for (JsonElement el : free) free(b, el.getAsJsonObject(), tex, renderType, ao == null || ao, part, x, y, id + "/quad" + k++);
            k = 0;
            if (parts != null) for (JsonElement el : parts) {
                JsonObject one = el.getAsJsonObject();
                int from = b.quads.size(), n = 0;
                if (one.has("elements")) for (JsonElement e : one.getAsJsonArray("elements")) element(b, e.getAsJsonObject(), tex, renderType, ao == null || ao, part, x, y, uvlock, id + "/part" + k + "/" + n++);
                n = 0;
                if (one.has("quads")) for (JsonElement e : one.getAsJsonArray("quads")) free(b, e.getAsJsonObject(), tex, renderType, ao == null || ao, part, x, y, id + "/part" + k + "/quad" + n++);
                When when = When.read(one, x, y);
                for (Quad q : b.quads.subList(from, b.quads.size())) q.when = when;
                k++;
            }
            if (sheets != null) for (Map.Entry<String, JsonElement> e : sheets.entrySet()) {
                String name = tex.get(e.getKey());
                for (int i = 0; i < 10 && name != null && name.startsWith("#"); i++) name = tex.get(name.substring(1));
                if (name == null) continue;
                for (Quad q : b.quads.subList(first, b.quads.size())) if (q.tex.id.equals(full(name))) {
                    boolean joined = e.getValue().isJsonPrimitive();
                    q.wide = joined ? -1 : e.getValue().getAsJsonArray().get(0).getAsInt();
                    q.high = joined ? -1 : e.getValue().getAsJsonArray().get(1).getAsInt();
                }
            }
        }

        /** A face with corners anywhere ({@code apoc_fx:kit}): the texture lies on it as its first, second and fourth corner say. */
        void free(Baked b, JsonObject o, Map<String, String> tex, String renderType, boolean ao, Turn part, int x, int y, String from) {
            double[][] p = new double[4][5];
            for (int i = 0; i < 4; i++) for (int j = 0; j < 5; j++) p[i][j] = o.getAsJsonArray("points").get(i).getAsJsonArray().get(j).getAsDouble();
            Quad q = new Quad();
            // Corner 0 is the texture's top left, 1 its bottom left, 3 its top right (counter-clockwise from the front).
            set(q, p[0][0] / 16, p[0][1] / 16, p[0][2] / 16, (p[3][0] - p[0][0]) / 16, (p[3][1] - p[0][1]) / 16, (p[3][2] - p[0][2]) / 16,
                    (p[1][0] - p[0][0]) / 16, (p[1][1] - p[0][1]) / 16, (p[1][2] - p[0][2]) / 16);
            Quad n = q.copy().done();
            if (n == null) return;
            double cx = p[2][0] / 16 - q.px, cy = p[2][1] / 16 - q.py, cz = p[2][2] / 16 - q.pz;
            double s = cx * n.ax + cy * n.ay + cz * n.az, t = cx * n.bx + cy * n.by + cz * n.bz;
            if (Math.abs(s - 1) > 1e-3 || Math.abs(t - 1) > 1e-3) q.poly = new double[] {0, 0, 0, 1, s, t, 1, 0};
            q.free = new double[] {p[0][3], p[0][4], p[3][3] - p[0][3], p[3][4] - p[0][4], p[1][3] - p[0][3], p[1][4] - p[0][4]};
            q.cull = o.has("cullface") ? FACES.indexOf(o.get("cullface").getAsString()) : -1;
            q.shade = !o.has("shade") || o.get("shade").getAsBoolean();
            q.ao = ao && (!o.has("ambientocclusion") || o.get("ambientocclusion").getAsBoolean());
            q.lit = o.has("light") ? o.get("light").getAsInt() : 0;
            q.from = from;
            String name = o.get("texture").getAsString();
            for (int i = 0; i < 10 && name != null && name.startsWith("#"); i++) name = tex.get(name.substring(1));
            q.tex = assets.texture(full(name == null ? "missing" : name));
            q.blend = renderType.contains("translucent");
            b.quads.add(place(q, part, x, y, false));
        }

        static Turn transform(JsonObject t) {
            if (t.has("matrix")) {
                double[][] m = new double[3][4];
                JsonArray rows = t.getAsJsonArray("matrix");
                for (int i = 0; i < 3; i++) for (int j = 0; j < 4; j++) m[i][j] = rows.get(i).getAsJsonArray().get(j).getAsDouble();
                return (x, y, z) -> new double[] {m[0][0] * x + m[0][1] * y + m[0][2] * z + m[0][3], m[1][0] * x + m[1][1] * y + m[1][2] * z + m[1][3], m[2][0] * x + m[2][1] * y + m[2][2] * z + m[2][3]};
            }
            double[] tr = t.has("translation") ? vec(t.getAsJsonArray("translation")) : new double[3];
            return (x, y, z) -> new double[] {x + tr[0], y + tr[1], z + tr[2]};
        }

        static double[] vec(JsonArray a) {
            return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
        }

        void element(Baked b, JsonObject el, Map<String, String> tex, String renderType, boolean ao, Turn part, int x, int y, boolean uvlock, String from) {
            double[] f = vec(el.getAsJsonArray("from")), t = vec(el.getAsJsonArray("to"));
            int light = 0;
            if (el.has("neoforge_data")) {
                JsonObject n = el.getAsJsonObject("neoforge_data");
                if (n.has("block_light")) light = n.get("block_light").getAsInt();
                if (n.has("ambient_occlusion") && !n.get("ambient_occlusion").getAsBoolean()) ao = false;
            }
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject("faces").entrySet()) {
                JsonObject s = e.getValue().getAsJsonObject();
                double x0 = f[0] / 16, y0 = f[1] / 16, z0 = f[2] / 16, x1 = t[0] / 16, y1 = t[1] / 16, z1 = t[2] / 16;
                Quad q = new Quad();
                String face = e.getKey();
                double[] uv;
                switch (face) {
                    case "north" -> { set(q, x1, y1, z0, x0 - x1, 0, 0, 0, y0 - y1, 0); uv = new double[] {16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]}; }
                    case "south" -> { set(q, x0, y1, z1, x1 - x0, 0, 0, 0, y0 - y1, 0); uv = new double[] {f[0], 16 - t[1], t[0], 16 - f[1]}; }
                    case "east" -> { set(q, x1, y1, z1, 0, 0, z0 - z1, 0, y0 - y1, 0); uv = new double[] {16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]}; }
                    case "west" -> { set(q, x0, y1, z0, 0, 0, z1 - z0, 0, y0 - y1, 0); uv = new double[] {f[2], 16 - t[1], t[2], 16 - f[1]}; }
                    case "up" -> { set(q, x0, y1, z0, x1 - x0, 0, 0, 0, 0, z1 - z0); uv = new double[] {f[0], f[2], t[0], t[2]}; }
                    default -> { set(q, x0, y0, z1, x1 - x0, 0, 0, 0, 0, z0 - z1); uv = new double[] {f[0], 16 - t[2], t[0], 16 - f[2]}; }
                }
                if (s.has("uv")) for (int i = 0; i < 4; i++) uv[i] = s.getAsJsonArray("uv").get(i).getAsDouble();
                q.u0 = uv[0]; q.v0 = uv[1]; q.u1 = uv[2]; q.v1 = uv[3];
                q.rot = s.has("rotation") ? s.get("rotation").getAsInt() : 0;
                q.tint = s.has("tintindex") ? s.get("tintindex").getAsInt() : -1;
                q.cull = s.has("cullface") ? FACES.indexOf(s.get("cullface").getAsString()) : -1;
                q.shade = !el.has("shade") || el.get("shade").getAsBoolean();
                q.ao = ao;
                q.lit = light;
                if (s.has("neoforge_data") && s.getAsJsonObject("neoforge_data").has("block_light")) q.lit = s.getAsJsonObject("neoforge_data").get("block_light").getAsInt();
                q.from = from + ":" + face;
                String name = s.get("texture").getAsString();
                for (int i = 0; i < 10 && name != null && name.startsWith("#"); i++) name = tex.get(name.substring(1));
                q.tex = assets.texture(full(name == null ? "missing" : name));
                q.blend = renderType.contains("translucent") || space(b.name).equals("minecraft") && !q.tex.opaque;
                if (el.has("rotation")) {
                    JsonObject r = el.getAsJsonObject("rotation");
                    double[] o = vec(r.getAsJsonArray("origin"));
                    char axis = r.get("axis").getAsString().charAt(0);
                    double angle = r.get("angle").getAsDouble();
                    double k = r.has("rescale") && r.get("rescale").getAsBoolean() ? 1 / Math.cos(Math.toRadians(Math.abs(angle) > 22.5 ? 45 : 22.5)) : 1;
                    q = turned(q, (px, py, pz) -> {
                        double[] p = about(axis, angle, px - o[0] / 16, py - o[1] / 16, pz - o[2] / 16);
                        for (int i = 0; i < 3; i++) if ("xyz".charAt(i) != axis) p[i] *= k;
                        return new double[] {p[0] + o[0] / 16, p[1] + o[1] / 16, p[2] + o[2] / 16};
                    });
                }
                b.quads.add(place(q, part, x, y, uvlock));
            }
        }

        /** Turns a face with its part, then as the block state turns the whole model. */
        static Quad place(Quad q, Turn part, int x, int y, boolean uvlock) {
            if (part != null) q = turned(q, part);
            if (x == 0 && y == 0) return q;
            Turn whole = (px, py, pz) -> {
                double[] p = about('x', -x, px - .5, py - .5, pz - .5);
                p = about('y', -y, p[0], p[1], p[2]);
                return new double[] {p[0] + .5, p[1] + .5, p[2] + .5};
            };
            q = turned(q, whole);
            if (q.cull >= 0) {
                int[] d = DIRS[q.cull];
                double[] p = whole.apply(d[0] + .5, d[1] + .5, d[2] + .5);
                for (int i = 0; i < 6; i++) if (Math.abs(p[0] - .5 - DIRS[i][0]) + Math.abs(p[1] - .5 - DIRS[i][1]) + Math.abs(p[2] - .5 - DIRS[i][2]) < 0.1) {
                    q.cull = i;
                    break;
                }
            }
            if (uvlock) lock(q);
            return q;
        }

        static void set(Quad q, double px, double py, double pz, double ux, double uy, double uz, double vx, double vy, double vz) {
            q.px = px; q.py = py; q.pz = pz; q.ux = ux; q.uy = uy; q.uz = uz; q.vx = vx; q.vy = vy; q.vz = vz;
        }

        /** uvlock: the texture stays as it lies in the world, however the model is turned. */
        static void lock(Quad q) {
            if (q.copy().done() == null) return;
            Quad n = q.copy().done();
            double[] l = q.lo(), h = q.hi();
            Quad r = new Quad();
            if (n.ny > .9) { set(r, l[0], h[1], l[2], h[0] - l[0], 0, 0, 0, 0, h[2] - l[2]); r.u0 = l[0]; r.v0 = l[2]; r.u1 = h[0]; r.v1 = h[2]; }
            else if (n.ny < -.9) { set(r, l[0], l[1], h[2], h[0] - l[0], 0, 0, 0, 0, l[2] - h[2]); r.u0 = l[0]; r.v0 = 1 - h[2]; r.u1 = h[0]; r.v1 = 1 - l[2]; }
            else if (n.nz < -.9) { set(r, h[0], h[1], l[2], l[0] - h[0], 0, 0, 0, l[1] - h[1], 0); r.u0 = 1 - h[0]; r.v0 = 1 - h[1]; r.u1 = 1 - l[0]; r.v1 = 1 - l[1]; }
            else if (n.nz > .9) { set(r, l[0], h[1], h[2], h[0] - l[0], 0, 0, 0, l[1] - h[1], 0); r.u0 = l[0]; r.v0 = 1 - h[1]; r.u1 = h[0]; r.v1 = 1 - l[1]; }
            else if (n.nx > .9) { set(r, h[0], h[1], h[2], 0, 0, l[2] - h[2], 0, l[1] - h[1], 0); r.u0 = 1 - h[2]; r.v0 = 1 - h[1]; r.u1 = 1 - l[2]; r.v1 = 1 - l[1]; }
            else if (n.nx < -.9) { set(r, l[0], h[1], l[2], 0, 0, h[2] - l[2], 0, l[1] - h[1], 0); r.u0 = l[2]; r.v0 = 1 - h[1]; r.u1 = h[2]; r.v1 = 1 - l[1]; }
            else return;
            set(q, r.px, r.py, r.pz, r.ux, r.uy, r.uz, r.vx, r.vy, r.vz);
            q.u0 = r.u0 * 16; q.v0 = r.v0 * 16; q.u1 = r.u1 * 16; q.v1 = r.v1 * 16;
            q.rot = 0;
        }
    }

    // ------------------------------------------------------------------------------------------------------- templates

    static Object nbt(byte[] raw) throws IOException {
        InputStream in = new ByteArrayInputStream(raw);
        if (raw.length > 2 && (raw[0] & 255) == 0x1f && (raw[1] & 255) == 0x8b) in = new GZIPInputStream(in);
        DataInputStream s = new DataInputStream(new java.io.BufferedInputStream(in));
        int t = s.readByte();
        s.readUTF();
        return tag(s, t);
    }

    static Object tag(DataInputStream s, int t) throws IOException {
        switch (t) {
            case 1: return (int) s.readByte();
            case 2: return (int) s.readShort();
            case 3: return s.readInt();
            case 4: return s.readLong();
            case 5: return (double) s.readFloat();
            case 6: return s.readDouble();
            case 7: { byte[] b = new byte[s.readInt()]; s.readFully(b); return b; }
            case 8: return s.readUTF();
            case 9: {
                int k = s.readByte(), n = s.readInt();
                List<Object> out = new ArrayList<>(Math.max(0, n));
                for (int i = 0; i < n; i++) out.add(tag(s, k));
                return out;
            }
            case 10: {
                Map<String, Object> out = new LinkedHashMap<>();
                for (int k; (k = s.readByte()) != 0; ) {
                    String name = s.readUTF();
                    out.put(name, tag(s, k));
                }
                return out;
            }
            case 11: { int[] a = new int[s.readInt()]; for (int i = 0; i < a.length; i++) a[i] = s.readInt(); return a; }
            case 12: { long[] a = new long[s.readInt()]; for (int i = 0; i < a.length; i++) a[i] = s.readLong(); return a; }
            default: throw new IOException("tag " + t);
        }
    }

    record Jigsaw(int[] at, String front, String top, String name, String target, String pool, String becomes) {}

    static final class Template {
        int[] size;
        final List<int[]> at = new ArrayList<>();
        final List<String> state = new ArrayList<>();
        final List<Jigsaw> jigsaws = new ArrayList<>();
        final Map<String, Object> nbt = new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    static Template template(byte[] raw) throws IOException {
        Map<String, Object> root = (Map<String, Object>) nbt(raw);
        Template out = new Template();
        List<Object> size = (List<Object>) root.get("size");
        out.size = new int[] {(int) size.get(0), (int) size.get(1), (int) size.get(2)};
        List<Object> pal = (List<Object>) root.get("palette");
        if (pal == null) pal = (List<Object>) ((List<Object>) root.get("palettes")).get(0);
        List<String> names = new ArrayList<>();
        for (Object o : pal) names.add(state((Map<String, Object>) o));
        for (Object o : (List<Object>) root.get("blocks")) {
            Map<String, Object> b = (Map<String, Object>) o;
            List<Object> p = (List<Object>) b.get("pos");
            int[] at = {(int) p.get(0), (int) p.get(1), (int) p.get(2)};
            String s = names.get((int) b.get("state"));
            if (s.startsWith("minecraft:jigsaw")) {
                Map<String, Object> n = (Map<String, Object>) b.get("nbt");
                String orient = new Baked(s).props.getOrDefault("orientation", "north_up");
                String[] two = orient.split("_");
                out.jigsaws.add(new Jigsaw(at, two[0], two[1], (String) n.get("name"), (String) n.get("target"), (String) n.get("pool"), (String) n.getOrDefault("final_state", "minecraft:air")));
                s = (String) n.getOrDefault("final_state", "minecraft:air");
            }
            out.at.add(at);
            out.state.add(s);
            if (b.get("nbt") instanceof Map<?, ?> m) out.nbt.put(at[0] + "," + at[1] + "," + at[2], m);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static String state(Map<String, Object> o) {
        String n = (String) o.get("Name");
        if (!(o.get("Properties") instanceof Map<?, ?> p) || p.isEmpty()) return n;
        StringBuilder sb = new StringBuilder(n).append('[');
        for (Map.Entry<String, Object> e : new TreeMap<>((Map<String, Object>) p).entrySet()) sb.append(e.getKey()).append('=').append(e.getValue()).append(',');
        sb.setCharAt(sb.length() - 1, ']');
        return sb.toString();
    }

    static final List<String> RING = List.of("north", "east", "south", "west");

    static String turnState(String s, int quarter) {
        if (quarter == 0 || s.indexOf('[') < 0) return s;
        Baked b = new Baked(s);
        Map<String, String> p = new TreeMap<>(b.props), was = b.props;
        for (Map.Entry<String, String> e : was.entrySet()) {
            int i = RING.indexOf(e.getValue());
            if (e.getKey().equals("facing") && i >= 0) p.put("facing", RING.get((i + quarter) % 4));
            if (e.getKey().equals("axis") && quarter % 2 == 1) p.put("axis", e.getValue().equals("x") ? "z" : e.getValue().equals("z") ? "x" : "y");
            if (e.getKey().equals("rotation")) p.put("rotation", String.valueOf((Integer.parseInt(e.getValue()) + 4 * quarter) % 16));
            int j = RING.indexOf(e.getKey());
            if (j >= 0) p.put(RING.get((j + quarter) % 4), e.getValue());
        }
        StringBuilder sb = new StringBuilder(b.name).append('[');
        for (Map.Entry<String, String> e : p.entrySet()) sb.append(e.getKey()).append('=').append(e.getValue()).append(',');
        sb.setCharAt(sb.length() - 1, ']');
        return sb.toString();
    }

    /** A quarter turn clockwise seen from above, as many times as asked, about the origin's cell. */
    static int[] turnPos(int[] p, int quarter) {
        int x = p[0], z = p[2];
        for (int i = 0; i < quarter; i++) {
            int nx = -z;
            z = x;
            x = nx;
        }
        return new int[] {x, p[1], z};
    }

    // ----------------------------------------------------------------------------------------------------------- scene

    static final class Scene {
        final Assets assets;
        final Baker baker;
        final Map<Long, String> cells = new HashMap<>();
        final List<Quad> loose = new ArrayList<>();
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        int w, h, l;
        Baked[] grid;
        Quad[][] extra;                                                      // what reaches into a cell from its neighbours
        byte[] sky, block;
        double[] clipLo = {-1e9, -1e9, -1e9}, clipHi = {1e9, 1e9, 1e9};
        final Map<String, String> pieces = new LinkedHashMap<>();

        Scene(Assets assets, Baker baker) {
            this.assets = assets;
            this.baker = baker;
        }

        static long key(int x, int y, int z) {
            return (x + 0x100000L) << 42 | (y + 0x100000L) << 21 | (z + 0x100000L);
        }

        void put(int x, int y, int z, String state) {
            if (state.startsWith("minecraft:structure_void")) return;
            cells.put(key(x, y, z), state);
            x0 = Math.min(x0, x); y0 = Math.min(y0, y); z0 = Math.min(z0, z);
            x1 = Math.max(x1, x); y1 = Math.max(y1, y); z1 = Math.max(z1, z);
        }

        void add(JsonObject o) throws IOException {
            int[] at = o.has("at") ? ints(o.getAsJsonArray("at")) : new int[3];
            int turn = o.has("turn") ? o.get("turn").getAsInt() / 90 & 3 : 0;
            if (o.has("block")) put(at[0], at[1], at[2], o.get("block").getAsString());
            else if (o.has("fill")) {
                int[] f = ints(o.getAsJsonArray("from")), t = ints(o.getAsJsonArray("to"));
                for (int x = f[0]; x <= t[0]; x++) for (int y = f[1]; y <= t[1]; y++) for (int z = f[2]; z <= t[2]; z++) put(x, y, z, o.get("fill").getAsString());
            } else if (o.has("blocks")) {
                for (JsonElement e : o.getAsJsonArray("blocks")) {
                    JsonArray a = e.getAsJsonArray();
                    put(at[0] + a.get(1).getAsInt(), at[1] + a.get(2).getAsInt(), at[2] + a.get(3).getAsInt(), a.get(0).getAsString());
                }
            } else if (o.has("template") || o.has("file")) {
                String id = o.has("template") ? o.get("template").getAsString() : null;
                byte[] raw = id != null ? assets.read("data/" + space(id) + "/structure/" + path(id) + ".nbt") : Files.readAllBytes(Path.of(o.get("file").getAsString()));
                if (raw == null) throw new IOException("no template " + id);
                place(template(raw), at, turn, id == null || o.has("raw") ? null : o.has("processors") ? o.get("processors").getAsString() : processors(id), id);
            } else if (o.has("structure")) {
                assemble(o.get("structure").getAsString(), at);
            } else if (o.has("ground")) {
                ground(o, at);
            } else if (o.has("mesh")) {
                mesh(JsonParser.parseString(Files.readString(Path.of(o.get("mesh").getAsString()))).getAsJsonObject(), o.has("offset") ? Baker.vec(o.getAsJsonArray("offset")) : new double[] {at[0], at[1], at[2]});
            } else throw new IOException("what is " + o);
        }

        /**
         * The land a place stands in, wherever nothing is yet: so it comes last in the scene. {@code "slope"} climbs to the north by
         * {@code rise} over the place's own depth and goes on so outside it, {@code "level"} does not. {@code size} is the place's
         * width and depth, {@code at} its corner with y 0, the height of the ground at its front; {@code around} how far the land
         * goes on beside it, {@code rough} by how much it is uneven. With the place's {@code rim}, as its data has it, the land
         * outside is brought up or down to that by one block a block, as {@code Shaping} does in the game.
         */
        void ground(JsonObject o, int[] at) {
            int[] size = ints(o.getAsJsonArray("size"));
            double rise = o.has("rise") ? o.get("rise").getAsDouble() : 0, rough = o.has("rough") ? o.get("rough").getAsDouble() : 0;
            int around = o.has("around") ? o.get("around").getAsInt() : 24;
            boolean slope = o.get("ground").getAsString().equals("slope");
            String top = o.has("top") ? o.get("top").getAsString() : "apoc_facility:town_turf", under = o.has("under") ? o.get("under").getAsString() : "apoc_facility:town_soil";
            List<int[]> rim = new ArrayList<>();
            if (o.has("rim")) for (Map.Entry<String, JsonElement> side : o.getAsJsonObject("rim").entrySet()) {
                JsonArray row = side.getValue().getAsJsonArray();
                for (int i = 0; i < row.size(); i++) {
                    if (row.get(i).isJsonNull()) continue;
                    int x = side.getKey().equals("west") ? 0 : side.getKey().equals("east") ? size[0] - 1 : i, z = side.getKey().equals("north") ? 0 : side.getKey().equals("south") ? size[1] - 1 : i;
                    rim.add(new int[] {x, z, row.get(i).getAsInt()});
                }
            }
            int[][] heights = new int[size[0] + 2 * around][size[1] + 2 * around];
            int low = Integer.MAX_VALUE;
            for (int i = 0; i < heights.length; i++) for (int j = 0; j < heights[i].length; j++) {
                int x = i - around, z = j - around;
                double h = slope ? rise * (size[1] - 1 - z) / Math.max(1, size[1] - 1) : 0;
                h += rough * (Math.sin(x * .21 + z * .13) + Math.sin(z * .17 - x * .09 + 2) + Math.sin(x * .07 + 1)) / 3;
                boolean outside = x < 0 || z < 0 || x >= size[0] || z >= size[1];
                if (outside && !rim.isEmpty()) {
                    double near = Double.MAX_VALUE, sum = 0;
                    int of = 0;
                    for (int[] r : rim) {
                        double d = Math.hypot(r[0] - x, r[1] - z);
                        if (d < near - .01) { near = d; sum = 0; of = 0; }
                        if (d < near + .01) { sum += r[2]; of++; }
                    }
                    double t = sum / of;
                    h = Math.max(t - near, Math.min(t + near, h));
                }
                heights[i][j] = at[1] + (int) Math.round(h);
                low = Math.min(low, heights[i][j]);
            }
            for (int i = 0; i < heights.length; i++) for (int j = 0; j < heights[i].length; j++) for (int y = low - 4; y <= heights[i][j]; y++) {
                int x = at[0] + i - around, z = at[2] + j - around;
                if (!cells.containsKey(key(x, y, z))) put(x, y, z, y == heights[i][j] ? top : under);
            }
        }

        /** Loose quads (an entity's model, say): {"texture": "ns:entity/x" or "file": png, "quads": [{"p":[3], "u":[3], "v":[3], "uv":[u0,v0,u1,v1] in 0-1}]}, in blocks. */
        void mesh(JsonObject m, double[] at) throws IOException {
            Texture tex;
            if (m.has("file")) {
                BufferedImage im = ImageIO.read(Path.of(m.get("file").getAsString()).toFile());
                tex = new Texture(m.get("file").getAsString(), im.getWidth(), im.getHeight(), im.getRGB(0, 0, im.getWidth(), im.getHeight(), null, 0, im.getWidth()));
            } else tex = assets.texture(full(m.get("texture").getAsString()));
            int k = 0;
            for (JsonElement e : m.getAsJsonArray("quads")) {
                JsonObject o = e.getAsJsonObject();
                Quad q = new Quad();
                double[] p = Baker.vec(o.getAsJsonArray("p")), u = Baker.vec(o.getAsJsonArray("u")), v = Baker.vec(o.getAsJsonArray("v"));
                Baker.set(q, p[0] + at[0], p[1] + at[1], p[2] + at[2], u[0], u[1], u[2], v[0], v[1], v[2]);
                JsonArray uv = o.getAsJsonArray("uv");
                q.u0 = uv.get(0).getAsDouble() * 16; q.v0 = uv.get(1).getAsDouble() * 16; q.u1 = uv.get(2).getAsDouble() * 16; q.v1 = uv.get(3).getAsDouble() * 16;
                q.tex = tex;
                q.ao = m.has("ambientocclusion") && m.get("ambientocclusion").getAsBoolean();
                q.twoSided = m.has("two_sided") && m.get("two_sided").getAsBoolean();
                q.from = o.has("name") ? o.get("name").getAsString() : "quad " + k;
                k++;
                if (q.done() == null) continue;
                loose.add(q);
                double[] a = q.lo(), b = q.hi();
                x0 = Math.min(x0, (int) Math.floor(a[0])); y0 = Math.min(y0, (int) Math.floor(a[1])); z0 = Math.min(z0, (int) Math.floor(a[2]));
                x1 = Math.max(x1, (int) Math.floor(b[0])); y1 = Math.max(y1, (int) Math.floor(b[1])); z1 = Math.max(z1, (int) Math.floor(b[2]));
            }
        }

        void place(Template t, int[] at, int turn, String processors, String label) {
            Map<String, String> swaps = processors == null ? Map.of() : swaps(processors);
            for (int i = 0; i < t.at.size(); i++) {
                int[] p = t.at.get(i);
                String s = swaps.getOrDefault(p[0] + "," + p[1] + "," + p[2], t.state.get(i));
                int[] q = turnPos(p, turn);
                put(at[0] + q[0], at[1] + q[1], at[2] + q[2], turnState(s, turn));
            }
            for (Map.Entry<String, String> e : swaps.entrySet()) {
                String[] c = e.getKey().split(",");
                int[] q = turnPos(new int[] {Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])}, turn);
                put(at[0] + q[0], at[1] + q[1], at[2] + q[2], turnState(e.getValue(), turn));
            }
            if (label != null) pieces.put(label + "@" + at[0] + "," + at[1] + "," + at[2], label);
        }

        /** What the {@code apoc_facility:other_mods} processors put in: position to state. */
        Map<String, String> swaps(String id) {
            Map<String, String> out = new HashMap<>();
            JsonObject o = assets.json("data/" + space(id) + "/worldgen/processor_list/" + path(id) + ".json");
            if (!o.has("processors")) return out;
            for (JsonElement e : o.getAsJsonArray("processors")) {
                JsonObject p = e.getAsJsonObject();
                if (!p.has("processor_type") || !p.get("processor_type").getAsString().equals("apoc_facility:other_mods")) continue;
                for (JsonElement b : p.getAsJsonArray("blocks")) {
                    JsonObject c = b.getAsJsonObject();
                    int[] at = ints(c.getAsJsonArray("at"));
                    JsonObject s = c.getAsJsonObject("state");
                    StringBuilder sb = new StringBuilder(s.get("Name").getAsString());
                    if (s.has("Properties")) {
                        sb.append('[');
                        for (Map.Entry<String, JsonElement> kv : s.getAsJsonObject("Properties").entrySet()) sb.append(kv.getKey()).append('=').append(kv.getValue().getAsString()).append(',');
                        sb.setCharAt(sb.length() - 1, ']');
                    }
                    out.put(at[0] + "," + at[1] + "," + at[2], sb.toString());
                }
            }
            return out;
        }

        private Map<String, String> byTemplate;

        /** The processor list the pools use a template with, the plain (not ruined) one if there are several. */
        String processors(String template) {
            if (byTemplate == null) {
                byTemplate = new HashMap<>();
                for (Path dir : assets.dirs) try (Stream<Path> spaces = Files.isDirectory(dir.resolve("data")) ? Files.list(dir.resolve("data")) : Stream.empty()) {
                    for (Path space : spaces.toList()) for (String f : assets.list("data/" + space.getFileName() + "/worldgen/template_pool/")) {
                        JsonObject pool = assets.json(f);
                        if (pool.has("elements")) for (JsonElement e : pool.getAsJsonArray("elements")) {
                            JsonObject el = e.getAsJsonObject().getAsJsonObject("element");
                            if (el.has("location") && el.has("processors") && el.get("processors").isJsonPrimitive()) {
                                String p = el.get("processors").getAsString();
                                byTemplate.merge(el.get("location").getAsString(), p, (a, b) -> a.contains("ruined") ? b : a);
                            }
                        }
                    }
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            return byTemplate.get(template);
        }

        /** Puts a jigsaw structure together the way the game would, always taking a pool's first element. */
        void assemble(String structure, int[] at) throws IOException {
            JsonObject s = assets.json("data/" + space(structure) + "/worldgen/structure/" + path(structure) + ".json");
            if (!s.has("start_pool")) throw new IOException("no structure " + structure);
            record Todo(String pool, Jigsaw from, int[] at, int turn) {}
            ArrayDeque<Todo> todo = new ArrayDeque<>();
            todo.add(new Todo(s.get("start_pool").getAsString(), null, at, 0));
            Set<String> boxes = new LinkedHashSet<>();
            int guard = 0;
            while (!todo.isEmpty() && guard++ < 400) {
                Todo job = todo.poll();
                JsonObject pool = assets.json("data/" + space(job.pool) + "/worldgen/template_pool/" + path(job.pool) + ".json");
                if (!pool.has("elements") || pool.getAsJsonArray("elements").isEmpty()) continue;
                JsonObject el = pool.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("element");
                if (!el.has("location")) continue;
                String loc = el.get("location").getAsString();
                byte[] raw = assets.read("data/" + space(loc) + "/structure/" + path(loc) + ".nbt");
                if (raw == null) {
                    MISSING.add("template " + loc);
                    continue;
                }
                Template t = template(raw);
                int turn = 0;
                int[] origin = job.at;
                Jigsaw used = null;
                if (job.from != null) {
                    String front = turnDir(job.from.front, job.turn);
                    int[] d = DIRS[FACES.indexOf(front)];
                    int[] a = turnPos(job.from.at, job.turn);
                    int[] meet = {job.at[0] + a[0] + d[0], job.at[1] + a[1] + d[1], job.at[2] + a[2] + d[2]};
                    find:
                    for (Jigsaw j : t.jigsaws) for (int r = 0; r < 4; r++) {
                        if (!j.name.equals(job.from.target)) continue;
                        int[] e = DIRS[FACES.indexOf(turnDir(j.front, r))];
                        if (e[0] != -d[0] || e[1] != -d[1] || e[2] != -d[2]) continue;
                        if (d[1] != 0 && !turnDir(j.top, r).equals(turnDir(job.from.top, job.turn))) continue;
                        turn = r;
                        used = j;
                        int[] b = turnPos(j.at, r);
                        origin = new int[] {meet[0] - b[0], meet[1] - b[1], meet[2] - b[2]};
                        break find;
                    }
                    if (used == null) continue;
                }
                if (!boxes.add(origin[0] + "," + origin[1] + "," + origin[2] + "/" + loc)) continue;
                place(t, origin, turn, el.has("processors") && el.get("processors").isJsonPrimitive() ? el.get("processors").getAsString() : null, loc);
                for (Jigsaw j : t.jigsaws) if (j != used && !j.pool.equals("minecraft:empty")) todo.add(new Todo(j.pool, j, origin, turn));
            }
        }

        static String turnDir(String d, int quarter) {
            int i = RING.indexOf(d);
            return i < 0 ? d : RING.get((i + quarter) % 4);
        }

        void freeze(boolean light) {
            if (x0 > x1) {
                x0 = y0 = z0 = 0;
                x1 = y1 = z1 = 0;
            }
            // Room all round for models that reach out of their block.
            x0 -= 3; y0 -= 3; z0 -= 3; x1 += 3; y1 += 3; z1 += 3;
            w = x1 - x0 + 1; h = y1 - y0 + 1; l = z1 - z0 + 1;
            grid = new Baked[w * h * l];
            extra = new Quad[w * h * l][];
            Map<Integer, List<Quad>> more = new HashMap<>();
            for (Map.Entry<Long, String> e : cells.entrySet()) {
                long k = e.getKey();
                int x = (int) (k >>> 42) - 0x100000, y = (int) (k >>> 21 & 0x1FFFFF) - 0x100000, z = (int) (k & 0x1FFFFF) - 0x100000;
                if (x + .5 < clipLo[0] || x + .5 > clipHi[0] || y + .5 < clipLo[1] || y + .5 > clipHi[1] || z + .5 < clipLo[2] || z + .5 > clipHi[2]) continue;
                Baked b = baker.bake(e.getValue());
                if (!b.air) grid[at(x, y, z)] = b;
            }
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                Baked b = grid[at(x, y, z)];
                if (b == null || b.quads.isEmpty()) continue;
                int joins = 0;
                for (int i = 0; i < 6; i++) joins |= joins(x, y, z, DIRS[i][0], DIRS[i][1], DIRS[i][2]) << i;
                b = grid[at(x, y, z)] = b.at(joins, x, y, z);
                if (b.lo[0] >= -1e-6 && b.lo[1] >= -1e-6 && b.lo[2] >= -1e-6 && b.hi[0] <= 1 + 1e-6 && b.hi[1] <= 1 + 1e-6 && b.hi[2] <= 1 + 1e-6) continue;
                for (Quad q : b.quads) spread(q.moved(x, y, z), x, y, z, more);
            }
            for (Quad q : loose) spread(q, Integer.MIN_VALUE, 0, 0, more);
            for (Map.Entry<Integer, List<Quad>> e : more.entrySet()) extra[e.getKey()] = e.getValue().toArray(new Quad[0]);
            if (light) flood();
        }

        private void spread(Quad q, int ox, int oy, int oz, Map<Integer, List<Quad>> more) {
            double[] a = q.lo(), b = q.hi();
            q.cull = -1;
            for (int x = floor(a[0] - 1e-6); x <= floor(b[0] + 1e-6); x++) for (int y = floor(a[1] - 1e-6); y <= floor(b[1] + 1e-6); y++) for (int z = floor(a[2] - 1e-6); z <= floor(b[2] + 1e-6); z++) {
                if (x == ox && y == oy && z == oz || x < x0 || x > x1 || y < y0 || y > y1 || z < z0 || z > z1) continue;
                more.computeIfAbsent(at(x, y, z), k -> new ArrayList<>()).add(q);
            }
        }

        int at(int x, int y, int z) {
            return ((y - y0) * l + (z - z0)) * w + (x - x0);
        }

        Baked get(int x, int y, int z) {
            return x < x0 || x > x1 || y < y0 || y > y1 || z < z0 || z > z1 ? null : grid[at(x, y, z)];
        }

        /** Which picture of a joined set a face shows (KitModel.joined): 1 for the same block above, 2 to the right, 4 below, 8 to the left. */
        int joined(int x, int y, int z, int side) {
            int[][] up = {{0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}}, right = {{1, 0, 0}, {1, 0, 0}, {-1, 0, 0}, {1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
            int[] u = up[side], r = right[side];
            return joins(x, y, z, u[0], u[1], u[2]) | joins(x, y, z, r[0], r[1], r[2]) << 1 | joins(x, y, z, -u[0], -u[1], -u[2]) << 2 | joins(x, y, z, -r[0], -r[1], -r[2]) << 3;
        }

        private int joins(int x, int y, int z, int dx, int dy, int dz) {
            Baked a = get(x, y, z), b = get(x + dx, y + dy, z + dz);
            return a != null && b != null && a.name.equals(b.name) && java.util.Objects.equals(a.props.get("facing"), b.props.get("facing"))
                    && a.alike.stream().allMatch(p -> java.util.Objects.equals(a.props.get(p), b.props.get(p))) ? 1 : 0;
        }

        boolean solid(int x, int y, int z) {
            Baked b = get(x, y, z);
            return b != null && b.solid;
        }

        void flood() {
            sky = new byte[grid.length];
            block = new byte[grid.length];
            ArrayDeque<int[]> q = new ArrayDeque<>(), p = new ArrayDeque<>();
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y1; y >= y0; y--) {
                if (solid(x, y, z)) break;
                sky[at(x, y, z)] = 15;
            }
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y1; y >= y0; y--) {
                int i = at(x, y, z);
                if (sky[i] == 15) q.add(new int[] {x, y, z});
                if (grid[i] != null && grid[i].glow > 0) {
                    block[i] = (byte) grid[i].glow;
                    p.add(new int[] {x, y, z});
                }
            }
            spread(q, sky);
            spread(p, block);
        }

        private void spread(ArrayDeque<int[]> q, byte[] into) {
            while (!q.isEmpty()) {
                int[] c = q.poll();
                int v = into[at(c[0], c[1], c[2])] - 1;
                if (v <= 0) continue;
                for (int[] d : DIRS) {
                    int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                    if (x < x0 || x > x1 || y < y0 || y > y1 || z < z0 || z > z1 || solid(x, y, z)) continue;
                    int i = at(x, y, z);
                    if (into[i] < v) {
                        into[i] = (byte) v;
                        q.add(new int[] {x, y, z});
                    }
                }
            }
        }

        /** The light at a point, blended over the cells round it that are not solid. */
        double light(byte[] of, double x, double y, double z) {
            double fx = x - .5, fy = y - .5, fz = z - .5, sum = 0, weight = 0;
            int ix = floor(fx), iy = floor(fy), iz = floor(fz);
            for (int k = 0; k < 8; k++) {
                int cx = ix + (k & 1), cy = iy + (k >> 1 & 1), cz = iz + (k >> 2);
                double g = (1 - Math.abs(fx - cx)) * (1 - Math.abs(fy - cy)) * (1 - Math.abs(fz - cz));
                if (g <= 0) continue;
                boolean out = cx < x0 || cx > x1 || cy < y0 || cy > y1 || cz < z0 || cz > z1;
                if (!out && solid(cx, cy, cz)) continue;
                sum += g * (out ? of == sky ? 15 : 0 : of[at(cx, cy, cz)]);
                weight += g;
            }
            return weight < 1e-6 ? 0 : sum / weight;
        }
    }

    static int floor(double v) {
        return (int) Math.floor(v);
    }

    static int[] ints(JsonArray a) {
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsInt();
        return out;
    }

    // --------------------------------------------------------------------------------------------------------- tracing

    static final class Hit {
        double t, s, r, rival;
        Quad source;
        long home;
        Quad quad, other;
        int x, y, z;
        Baked block;
        boolean back;
    }

    enum Mode { LOOK, FLICKER, HOLES }

    /** The nearest face along a ray past {@code tMin}. With {@code anySide} the backs of faces count too. */
    static Hit trace(Scene sc, double ox, double oy, double oz, double dx, double dy, double dz, double tMin, double tMax, boolean anySide, Hit hit) {
        hit.quad = null;
        hit.source = null;
        hit.other = null;
        hit.t = tMax;
        // Into the grid.
        double t0 = tMin, t1 = tMax;
        double[] o = {ox, oy, oz}, d = {dx, dy, dz}, lo = {sc.x0, sc.y0, sc.z0}, hi = {sc.x1 + 1, sc.y1 + 1, sc.z1 + 1};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-12) {
                if (o[i] < lo[i] || o[i] > hi[i]) return hit;
                continue;
            }
            double a = (lo[i] - o[i]) / d[i], b = (hi[i] - o[i]) / d[i];
            t0 = Math.max(t0, Math.min(a, b));
            t1 = Math.min(t1, Math.max(a, b));
        }
        if (t0 > t1) return hit;
        double e = t0 + 1e-9;
        int x = clamp(floor(ox + dx * e), sc.x0, sc.x1), y = clamp(floor(oy + dy * e), sc.y0, sc.y1), z = clamp(floor(oz + dz * e), sc.z0, sc.z1);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tx = Math.abs(dx) < 1e-12 ? 1e18 : ((dx > 0 ? x + 1 : x) - ox) / dx, ty = Math.abs(dy) < 1e-12 ? 1e18 : ((dy > 0 ? y + 1 : y) - oy) / dy, tz = Math.abs(dz) < 1e-12 ? 1e18 : ((dz > 0 ? z + 1 : z) - oz) / dz;
        double ix = Math.abs(dx) < 1e-12 ? 1e18 : Math.abs(1 / dx), iy = Math.abs(dy) < 1e-12 ? 1e18 : Math.abs(1 / dy), iz = Math.abs(dz) < 1e-12 ? 1e18 : Math.abs(1 / dz);
        while (true) {
            int i = sc.at(x, y, z);
            Baked b = sc.grid[i];
            if (b != null) for (Quad q : b.quads) test(sc, q, b, x, y, z, ox - x, oy - y, oz - z, dx, dy, dz, tMin, anySide, hit);
            Quad[] more = sc.extra[i];
            if (more != null) for (Quad q : more) test(sc, q, null, x, y, z, ox, oy, oz, dx, dy, dz, tMin, anySide, hit);
            double exit = Math.min(tx, Math.min(ty, tz));
            if (hit.quad != null && hit.t <= exit + 1e-4 || exit > t1) return hit;
            if (tx <= ty && tx <= tz) { x += sx; tx += ix; if (x < sc.x0 || x > sc.x1) return hit; }
            else if (ty <= tz) { y += sy; ty += iy; if (y < sc.y0 || y > sc.y1) return hit; }
            else { z += sz; tz += iz; if (z < sc.z0 || z > sc.z1) return hit; }
        }
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static void test(Scene sc, Quad q, Baked b, int x, int y, int z, double ox, double oy, double oz, double dx, double dy, double dz, double tMin, boolean anySide, Hit hit) {
        double dn = q.nx * dx + q.ny * dy + q.nz * dz;
        boolean back = dn > 0;
        if (Math.abs(dn) < 1e-9 || back && !anySide && !q.twoSided) return;
        double t = (q.d - (q.nx * ox + q.ny * oy + q.nz * oz)) / dn;
        if (t <= tMin || t > hit.t + 1e-3) return;
        double hx = ox + dx * t - q.px, hy = oy + dy * t - q.py, hz = oz + dz * t - q.pz;
        double s = hx * q.ax + hy * q.ay + hz * q.az, r = hx * q.bx + hy * q.by + hz * q.bz;
        if (!q.inside(s, r)) return;
        if (q.cull >= 0 && b != null) {
            int[] c = DIRS[q.cull];
            Baked n = sc.get(x + c[0], y + c[1], z + c[2]);
            if (n != null && (n.solid || n.state.equals(b.state) && b.glassy || b.fluid && n.fluid)) return;
        }
        Quad source = q.source != null ? q.source : q;
        long home = q.source != null ? q.home : cell(x, y, z);
        if (source == hit.source && home == hit.home) return;                // one face met twice: in its own block and in one it reaches into
        // A face that reaches out of its block is met in another's cell, but its sheet is laid from its own.
        if (q.source != null) { x = (int) (home >> 42) - 0x100000; y = (int) (home >> 21 & 0x1FFFFF) - 0x100000; z = (int) (home & 0x1FFFFF) - 0x100000; ox -= x; oy -= y; oz -= z; }
        if (!q.tex.opaque && ((q.wide != 0 ? q.laid(sc, x, y, z, ox + dx * t, oy + dy * t, oz + dz * t) : q.texel(s, r)) >>> 24) < 26) return;
        if (hit.quad != null && Math.abs(t - hit.t) < 1e-3 && !back && !hit.back) {
            // Two faces in one place that look the same way.
            if (hit.quad.nx * q.nx + hit.quad.ny * q.ny + hit.quad.nz * q.nz > 0.999) {
                hit.other = q;
                hit.rival = Math.abs(t - hit.t);
            }
            if (t >= hit.t) return;
            hit.other = hit.quad;
        } else if (t >= hit.t) return;
        else hit.other = null;
        hit.t = t; hit.s = s; hit.r = r; hit.quad = q; hit.source = source; hit.home = home; hit.x = x; hit.y = y; hit.z = z; hit.block = b; hit.back = back;
    }

    record Colour(double r, double g, double b) {}

    /** Optional scene lighting, evaluated after tinting and before fog. Keep implementations thread-safe. */
    interface Lighting {
        Colour apply(View view, Hit hit, double r, double g, double b, double face, double sky, double lamp, double day);
    }

    static final class View {
        Lighting lighting;
        int width = 1280, height = 720, ss = 2, threads = 8;
        boolean ortho, light = true;
        double[] eye = {0, 0, 0}, look = {0, 0, 1};
        double fov = 70, scale = 1, ambient = 0.35, fogEnd = 0, fogStart = 0;
        double[] centre = {0, 0, 0};
        double yaw, pitch;
        double[] sun;
        int skyTop = 0xFF9FB0BD, skyLow = 0xFFD5DBDC;
        boolean clear;                                                       // nothing behind the blocks
        Mode mode = Mode.LOOK;
        int grass = 0x7E9A55, leaves = 0x6A8F3C, water = 0x4A6F7C;
    }

    static double shade(Quad q) {
        if (!q.shade) return 1;
        return q.nx * q.nx * 0.6 + q.nz * q.nz * 0.8 + q.ny * q.ny * (q.ny > 0 ? 1 : 0.5);
    }

    /** The game's corner shading: how many of the cells round each corner of the face are solid. */
    static double ao(Scene sc, double x, double y, double z, Quad q) {
        double ax = Math.abs(q.nx), ay = Math.abs(q.ny), az = Math.abs(q.nz);
        if (Math.max(ax, Math.max(ay, az)) < 0.99) return 1;
        int axis = ax > .9 ? 0 : ay > .9 ? 1 : 2;
        double[] p = {x + q.nx * .02, y + q.ny * .02, z + q.nz * .02};
        int[] c = {floor(p[0]), floor(p[1]), floor(p[2])};
        if (sc.solid(c[0], c[1], c[2])) return 1;
        int a = (axis + 1) % 3, b = (axis + 2) % 3;
        double fa = p[a] - c[a], fb = p[b] - c[b], sum = 0;
        for (int k = 0; k < 4; k++) {
            int da = (k & 1) == 0 ? -1 : 1, db = (k & 2) == 0 ? -1 : 1;
            int[] s1 = c.clone(), s2 = c.clone(), s3 = c.clone();
            s1[a] += da; s2[b] += db; s3[a] += da; s3[b] += db;
            boolean o1 = sc.solid(s1[0], s1[1], s1[2]), o2 = sc.solid(s2[0], s2[1], s2[2]), o3 = o1 && o2 || sc.solid(s3[0], s3[1], s3[2]);
            double v = 1 - 0.2 * ((o1 ? 1 : 0) + (o2 ? 1 : 0) + (o3 ? 1 : 0));
            sum += v * ((k & 1) == 0 ? 1 - fa : fa) * ((k & 2) == 0 ? 1 - fb : fb);
        }
        return sum;
    }

    static int tint(View v, Quad q, Baked b) {
        if (q.tint < 0) return 0xFFFFFF;
        String n = b == null ? q.from : path(b.name);
        if (n.contains("water") || n.contains("sink") || n.contains("cauldron")) return v.water;
        if (n.contains("birch")) return 0x80A755;
        if (n.contains("spruce")) return 0x619961;
        if (n.contains("leaves") || n.contains("vine") || n.contains("ivy")) return v.leaves;
        return v.grass;
    }

    static void colour(Scene sc, View v, double ox, double oy, double oz, double dx, double dy, double dz, double[] rgb, Hit hit) {
        double a = 1;
        rgb[0] = rgb[1] = rgb[2] = rgb[3] = 0;
        double t = 1e-4;
        for (int layer = 0; layer < 12; layer++) {
            trace(sc, ox, oy, oz, dx, dy, dz, t, 1e6, v.mode == Mode.HOLES, hit);
            if (hit.quad == null) break;
            Quad q = hit.quad;
            t = hit.t + 1e-5;
            double hx = ox + dx * hit.t, hy = oy + dy * hit.t, hz = oz + dz * hit.t;
            int c = q.wide != 0 ? q.laid(sc, hit.x, hit.y, hit.z, hx - hit.x, hy - hit.y, hz - hit.z) : q.texel(hit.s, hit.r);
            double r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, alpha = q.blend ? (c >>> 24) / 255.0 : 1;
            int k = tint(v, q, hit.block);
            r *= (k >> 16 & 255) / 255.0; g *= (k >> 8 & 255) / 255.0; b *= (k & 255) / 255.0;
            double f = shade(q);
            if (q.ao && q.lit == 0) f *= ao(sc, hx, hy, hz, q);
            if (v.light && q.lit < 15) {
                double nx = hx + q.nx * .5, ny = hy + q.ny * .5, nz = hz + q.nz * .5;
                double s = sc.light(sc.sky, nx, ny, nz) / 15, w = Math.max(sc.light(sc.block, nx, ny, nz), q.lit) / 15;
                s = s / (4 - 3 * s); w = w / (4 - 3 * w);
                double day = v.ambient + (1 - v.ambient) * s;
                if (v.sun != null && s > 0.2 && q.nx * v.sun[0] + q.ny * v.sun[1] + q.nz * v.sun[2] > 0) {
                    Hit sh = trace(sc, hx, hy, hz, v.sun[0], v.sun[1], v.sun[2], 2e-3, 200, false, new Hit());
                    if (sh.quad != null && !sh.quad.blend) day *= 0.72;
                } else if (v.sun != null && s > 0.2) day *= 0.8;
                if (v.lighting == null) {
                    double lr = Math.max(day, w), lg = Math.max(day, w * 0.93), lb = Math.max(day, w * 0.8);
                    r *= f * lr; g *= f * lg; b *= f * lb;
                } else {
                    Colour lit = v.lighting.apply(v, hit, r, g, b, f, s, w, day);
                    r = lit.r(); g = lit.g(); b = lit.b();
                }
            } else {
                r *= f; g *= f; b *= f;
            }
            if (v.mode == Mode.FLICKER) {
                double grey = (r + g + b) / 3 * 0.6 + 60;
                r = g = b = grey;
                if (hit.other != null) { r = 255; g = 0; b = 220; }
            } else if (v.mode == Mode.HOLES) {
                double grey = (r + g + b) / 3 * 0.6 + 60;
                r = g = b = grey;
                if (hit.back && !Openings.twin(sc, hit, hx, hy, hz)) { r = 255; g = 30; b = 20; }
            }
            if (v.fogEnd > 0) {
                double m = Math.max(0, Math.min(1, (hit.t - v.fogStart) / (v.fogEnd - v.fogStart)));
                r += ((v.skyLow >> 16 & 255) - r) * m; g += ((v.skyLow >> 8 & 255) - g) * m; b += ((v.skyLow & 255) - b) * m;
            }
            rgb[0] += a * alpha * r; rgb[1] += a * alpha * g; rgb[2] += a * alpha * b;
            a *= 1 - alpha;
            if (a < 0.01) break;
        }
        rgb[3] = 1 - a;
        if (a >= 0.01 && !v.clear) {
            double m = Math.max(0, Math.min(1, v.ortho ? .5 : dy * 1.6));
            rgb[0] += a * ((v.skyLow >> 16 & 255) * (1 - m) + (v.skyTop >> 16 & 255) * m);
            rgb[1] += a * ((v.skyLow >> 8 & 255) * (1 - m) + (v.skyTop >> 8 & 255) * m);
            rgb[2] += a * ((v.skyLow & 255) * (1 - m) + (v.skyTop & 255) * m);
            rgb[3] = 1;
        }
    }

    static double[] unit(double... v) {
        double n = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[] {v[0] / n, v[1] / n, v[2] / n};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** For an orthographic view: aims at the middle of everything and picks the scale that fits it. */
    static void fit(Scene sc, View v, double margin) {
        double[] dir = direction(v.yaw, v.pitch), right = unit(cross(dir, new double[] {0, 1, 1e-9})), up = cross(right, dir);
        double u0 = 1e9, u1 = -1e9, w0 = 1e9, w1 = -1e9;
        List<double[]> pts = new ArrayList<>();
        for (int y = sc.y0; y <= sc.y1; y++) for (int z = sc.z0; z <= sc.z1; z++) for (int x = sc.x0; x <= sc.x1; x++) {
            Baked b = sc.grid[sc.at(x, y, z)];
            if (b == null || b.quads.isEmpty()) continue;
            if (b.solid && sc.solid(x + 1, y, z) && sc.solid(x - 1, y, z) && sc.solid(x, y + 1, z) && sc.solid(x, y - 1, z)) continue;
            double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
            for (Quad q : b.quads) for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], q.lo()[i]);
                hi[i] = Math.max(hi[i], q.hi()[i]);
            }
            for (int k = 0; k < 8; k++) pts.add(new double[] {x + ((k & 1) == 0 ? lo[0] : hi[0]), y + ((k & 2) == 0 ? lo[1] : hi[1]), z + ((k & 4) == 0 ? lo[2] : hi[2])});
        }
        for (Quad q : sc.loose) for (int k = 0; k < 4; k++) pts.add(new double[] {q.px + (k & 1) * q.ux + (k >> 1) * q.vx, q.py + (k & 1) * q.uy + (k >> 1) * q.vy, q.pz + (k & 1) * q.uz + (k >> 1) * q.vz});
        for (double[] p : pts) {
            double u = p[0] * right[0] + p[1] * right[1] + p[2] * right[2], w = p[0] * up[0] + p[1] * up[1] + p[2] * up[2];
            u0 = Math.min(u0, u); u1 = Math.max(u1, u); w0 = Math.min(w0, w); w1 = Math.max(w1, w);
        }
        if (u0 > u1) return;
        double cu = (u0 + u1) / 2, cw = (w0 + w1) / 2;
        v.centre = new double[] {right[0] * cu + up[0] * cw, right[1] * cu + up[1] * cw, right[2] * cu + up[2] * cw};
        v.scale = Math.min((v.width - 2 * margin) / Math.max(.1, u1 - u0), (v.height - 2 * margin) / Math.max(.1, w1 - w0));
    }

    /** Yaw as the game counts it (0 looks south, 90 west, 180 north), pitch down positive. */
    static double[] direction(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[] {-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
    }

    static BufferedImage draw(Scene sc, View v) {
        double[] dir = v.ortho ? direction(v.yaw, v.pitch) : unit(v.look[0] - v.eye[0], v.look[1] - v.eye[1], v.look[2] - v.eye[2]);
        double[] right = unit(cross(dir, new double[] {0, 1, 1e-9})), up = cross(right, dir);
        double tan = Math.tan(Math.toRadians(v.fov / 2));
        int[] out = new int[v.width * v.height];
        ForkJoinPool pool = new ForkJoinPool(v.threads);
        try {
            pool.submit(() -> IntStream.range(0, v.height).parallel().forEach(j -> {
                double[] c = new double[4];
                Hit hit = new Hit();
                for (int i = 0; i < v.width; i++) {
                    double r = 0, g = 0, b = 0, a = 0;
                    for (int k = 0; k < v.ss * v.ss; k++) {
                        double x = i + (k % v.ss + .5) / v.ss - v.width / 2.0, y = v.height / 2.0 - (j + (k / v.ss + .5) / v.ss);
                        if (v.ortho) {
                            double ex = x / v.scale, ey = y / v.scale;
                            colour(sc, v, v.centre[0] + right[0] * ex + up[0] * ey - dir[0] * 500, v.centre[1] + right[1] * ex + up[1] * ey - dir[1] * 500,
                                    v.centre[2] + right[2] * ex + up[2] * ey - dir[2] * 500, dir[0], dir[1], dir[2], c, hit);
                        } else {
                            double fx = x / (v.height / 2.0) * tan, fy = y / (v.height / 2.0) * tan;
                            double[] d = unit(dir[0] + right[0] * fx + up[0] * fy, dir[1] + right[1] * fx + up[1] * fy, dir[2] + right[2] * fx + up[2] * fy);
                            colour(sc, v, v.eye[0], v.eye[1], v.eye[2], d[0], d[1], d[2], c, hit);
                        }
                        r += c[0]; g += c[1]; b += c[2]; a += c[3];
                    }
                    int n = v.ss * v.ss;
                    double k = a > 0 && v.clear ? 1 / a : 1.0 / n;
                    out[j * v.width + i] = (int) Math.round(a / n * 255) << 24 | to8(r * k) << 16 | to8(g * k) << 8 | to8(b * k);
                }
            })).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            pool.shutdown();
        }
        BufferedImage im = new BufferedImage(v.width, v.height, BufferedImage.TYPE_INT_ARGB);
        im.setRGB(0, 0, v.width, v.height, out, 0, v.width);
        return im;
    }

    static int to8(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    // ----------------------------------------------------------------------------------------------------- the audits

    record Clash(String a, String b, String texA, String texB, double gap, double area, double[] at) {}

    /** Pairs of faces that look the same way in (nearly) one plane and overlap where both can be seen. */
    static List<Clash> clashes(List<Quad> quads, double near) {
        List<Clash> out = new ArrayList<>();
        for (int i = 0; i < quads.size(); i++) for (int j = i + 1; j < quads.size(); j++) {
            Clash c = When.meet(quads.get(i).when, quads.get(j).when) ? clash(quads.get(i), quads.get(j), near) : null;
            if (c != null) out.add(c);
        }
        return out;
    }

    static Clash clash(Quad a, Quad b, double near) {
        double dot = a.nx * b.nx + a.ny * b.ny + a.nz * b.nz;
        boolean both = a.twoSided || b.twoSided;
        if (dot < 0.9995 && !(both && dot < -0.9995)) return null;
        double gap = Math.abs(dot > 0 ? a.d - b.d : a.d + b.d);
        if (gap > near) return null;
        double[] al = a.lo(), ah = a.hi(), bl = b.lo(), bh = b.hi();
        for (int i = 0; i < 3; i++) if (al[i] > bh[i] + near + 1e-6 || bl[i] > ah[i] + near + 1e-6) return null;
        int hits = 0, n = 24, same = 0;
        double[] at = null;
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            double s = (i + .5) / n, t = (j + .5) / n;
            double x = a.px + a.ux * s + a.vx * t, y = a.py + a.uy * s + a.vy * t, z = a.pz + a.uz * s + a.vz * t;
            double hx = x - b.px, hy = y - b.py, hz = z - b.pz, p = hx * b.ax + hy * b.ay + hz * b.az, q = hx * b.bx + hy * b.by + hz * b.bz;
            if (b.poly == null && (p <= 0.001 || p >= .999 || q <= 0.001 || q >= .999) || !a.inside(s, t) || !b.inside(p, q)) continue;
            int ca = a.texel(s, t), cb = b.texel(p, q);
            if ((ca >>> 24) < 26 || (cb >>> 24) < 26) continue;
            hits++;
            if (ca == cb) same++;
            if (at == null) at = new double[] {x, y, z};
        }
        if (hits == 0 || same == hits) return null;                            // the same colours in the same place cannot be told apart
        double area = Math.sqrt((a.ux * a.ux + a.uy * a.uy + a.uz * a.uz) * (a.vx * a.vx + a.vy * a.vy + a.vz * a.vz)) * hits / (n * n);
        return area < 1e-5 ? null : new Clash(a.from, b.from, a.tex.id, b.tex.id, gap, area, at);
    }

    /** The share of rays into a model, from all round, that meet the back of a face first: they look in through a hole. */
    static double holes(Scene sc, double[] lo, double[] hi, Map<String, Integer> through, double[] seenAt) {
        int bad = 0, all = 0;
        double[] c = {(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2};
        double r = Math.sqrt(sq(hi[0] - lo[0]) + sq(hi[1] - lo[1]) + sq(hi[2] - lo[2])) / 2 + .1;
        Hit hit = new Hit();
        int dirs = 26, n = 28;
        for (int k = 0; k < dirs; k++) {
            // Evenly over the sphere, but from below only a little: few models are seen from there.
            double y = 1 - 2 * (k + .5) / dirs, m = Math.sqrt(1 - y * y), a = k * 2.399963;
            if (y < -0.55) continue;
            double[] d = {-m * Math.cos(a), -y, -m * Math.sin(a)}, u = unit(cross(d, new double[] {0.01, 1, 0.02})), v = cross(u, d);
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
                double p = ((i + .5) / n * 2 - 1) * r, q = ((j + .5) / n * 2 - 1) * r;
                trace(sc, c[0] + u[0] * p + v[0] * q - d[0] * 40, c[1] + u[1] * p + v[1] * q - d[1] * 40, c[2] + u[2] * p + v[2] * q - d[2] * 40, d[0], d[1], d[2], 0, 100, true, hit);
                if (hit.quad == null) continue;
                all++;
                if (!hit.back || hit.quad.twoSided) continue;
                // A thin sheet drawn on both sides has a front right behind this back.
                double keep = hit.t;
                Quad was = hit.quad;
                Hit next = trace(sc, c[0] + u[0] * p + v[0] * q - d[0] * 40, c[1] + u[1] * p + v[1] * q - d[1] * 40, c[2] + u[2] * p + v[2] * q - d[2] * 40, d[0], d[1], d[2], keep - 0.01, keep + 0.01, false, new Hit());
                if (next.quad != null) continue;
                bad++;
                through.merge(was.from, 1, Integer::sum);
                if (seenAt[3] == 0) {
                    seenAt[0] = d[0]; seenAt[1] = d[1]; seenAt[2] = d[2]; seenAt[3] = 1;
                }
            }
        }
        return all == 0 ? 0 : (double) bad / all;
    }

    static double sq(double v) {
        return v * v;
    }

    /** Every look a block has, one state for each: turned copies of a model count once. */
    static Map<String, String> looks(Assets assets, String block) {
        JsonObject bs = assets.json("assets/" + space(block) + "/blockstates/" + path(block) + ".json");
        Map<String, String> out = new LinkedHashMap<>();
        if (bs.has("variants")) {
            for (Map.Entry<String, JsonElement> e : bs.getAsJsonObject("variants").entrySet()) {
                JsonElement v = e.getValue();
                JsonObject o = v.isJsonArray() ? v.getAsJsonArray().get(0).getAsJsonObject() : v.getAsJsonObject();
                String m = o.get("model").getAsString();
                int turn = o.has("y") ? o.get("y").getAsInt() : 0;
                String s = block + (e.getKey().isEmpty() ? "" : "[" + e.getKey() + "]");
                if (!out.containsKey(m) || turn == 0 && !out.get(m).startsWith("0|")) out.put(m, (turn == 0 ? "0|" : turn + "|") + s);
            }
            out.replaceAll((k, v) -> v.substring(v.indexOf('|') + 1));
        } else if (bs.has("multipart")) {
            out.put("multipart", block);
            Set<String> props = new TreeSet<>();
            Pattern side = Pattern.compile("north|east|south|west|up|down");
            for (JsonElement p : bs.getAsJsonArray("multipart")) if (p.getAsJsonObject().has("when")) {
                for (Map.Entry<String, JsonElement> e : p.getAsJsonObject().getAsJsonObject("when").entrySet()) if (side.matcher(e.getKey()).matches()) props.add(e.getKey() + "=" + e.getValue().getAsString().split("\\|")[0]);
            }
            Map<String, String> one = new LinkedHashMap<>();
            for (String p : props) one.putIfAbsent(p.split("=")[0], p.split("=")[1]);
            StringBuilder sb = new StringBuilder();
            for (String d : List.of("east", "west")) if (one.containsKey(d)) sb.append(sb.isEmpty() ? "" : ",").append(d).append('=').append(one.get(d));
            if (!sb.isEmpty()) out.put("multipart joined", block + "[" + sb + "]");
        }
        return out;
    }

    static List<String> blocks(Assets assets, String glob) {
        List<String> out = new ArrayList<>();
        for (String one : glob.split(",")) {
            String s = space(one), p = path(one);
            Pattern re = Pattern.compile(Pattern.quote(p).replace("*", "\\E.*\\Q"));
            for (String f : assets.list("assets/" + s + "/blockstates/")) {
                String n = f.substring(("assets/" + s + "/blockstates/").length()).replace(".json", "");
                if (re.matcher(n).matches() && !out.contains(s + ":" + n)) out.add(s + ":" + n);
            }
        }
        return out;
    }

    static void audit(Assets assets, String glob, Path out, double near) throws IOException {
        JsonArray report = new JsonArray();
        Baker baker = new Baker(assets);
        for (String block : blocks(assets, glob)) for (Map.Entry<String, String> look : looks(assets, block).entrySet()) {
            Baked b = baker.bake(look.getValue());
            if (b.air || b.quads.isEmpty()) continue;
            JsonObject r = new JsonObject();
            List<Clash> cl = clashes(b.quads, near);
            Scene sc = new Scene(assets, baker);
            sc.put(0, 0, 0, look.getValue());
            sc.freeze(false);
            Map<String, Integer> through = new TreeMap<>();
            double[] from = new double[4];
            double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
            for (Quad q : b.quads) for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], q.lo()[i]);
                hi[i] = Math.max(hi[i], q.hi()[i]);
            }
            double open = holes(sc, lo, hi, through, from);
            if (cl.isEmpty() && open < 0.004) continue;
            r.addProperty("state", look.getValue());
            r.addProperty("model", look.getKey());
            r.addProperty("faces", b.quads.size());
            if (!cl.isEmpty()) r.add("flicker", clashJson(cl));
            if (open >= 0.004) {
                r.addProperty("see_through", Math.round(open * 1000) / 10.0 + "%");
                JsonArray t = new JsonArray();
                through.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(6).forEach(e -> t.add(e.getKey() + " x" + e.getValue()));
                r.add("inside_seen", t);
            }
            report.add(r);
        }
        write(out, report);
        System.out.println(report.size() + " looks with something to see to -> " + out);
    }

    static JsonArray clashJson(List<Clash> cl) {
        JsonArray f = new JsonArray();
        cl.stream().sorted((p, q) -> Double.compare(q.area, p.area)).limit(40).forEach(c -> {
            JsonObject o = new JsonObject();
            o.addProperty("a", c.a);
            o.addProperty("b", c.b);
            o.addProperty("gap_sixteenths", Math.round(c.gap * 16 * 1e4) / 1e4);
            o.addProperty("area_texels", Math.round(c.area * 256 * 10) / 10.0);
            o.addProperty("at", String.format("%.3f %.3f %.3f", c.at[0], c.at[1], c.at[2]));
            f.add(o);
        });
        return f;
    }

    static void write(Path out, JsonElement j) throws IOException {
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        Files.writeString(out, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(j));
    }

    /** Flicker between a block and its neighbours, over a whole scene: one entry for each pair of states and offset. */
    static JsonArray sceneClashes(Scene sc, double near) {
        Map<String, JsonObject> seen = new LinkedHashMap<>();
        for (int y = sc.y0; y <= sc.y1; y++) for (int z = sc.z0; z <= sc.z1; z++) for (int x = sc.x0; x <= sc.x1; x++) {
            Baked b = sc.grid[sc.at(x, y, z)];
            if (b == null || b.solid || b.fluid) continue;
            boolean big = b.lo[0] < -1e-6 || b.lo[1] < -1e-6 || b.lo[2] < -1e-6 || b.hi[0] > 1.000001 || b.hi[1] > 1.000001 || b.hi[2] > 1.000001;
            int reach = big ? 2 : 1;
            for (int dy = -reach; dy <= reach; dy++) for (int dz = -reach; dz <= reach; dz++) for (int dx = -reach; dx <= reach; dx++) {
                if (dx == 0 && dy == 0 && dz == 0 || !big && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 1) continue;
                Baked n = sc.get(x + dx, y + dy, z + dz);
                if (n == null || n.fluid) continue;
                String key = b.name + b.models + b.quads.size() + " | " + n.name + n.models + n.quads.size() + " | " + dx + " " + dy + " " + dz;
                JsonObject had = seen.get(key);
                if (had != null) {
                    if (had.has("times")) had.addProperty("times", had.get("times").getAsInt() + 1);
                    continue;
                }
                List<Clash> cl = new ArrayList<>();
                for (Quad p : b.quads) {
                    if (culled(sc, b, p, x, y, z)) continue;
                    for (Quad q : n.quads) {
                        if (p.nx * q.nx + p.ny * q.ny + p.nz * q.nz < 0.99 || culled(sc, n, q, x + dx, y + dy, z + dz)) continue;
                        Clash c = clash(p, q.moved(dx, dy, dz), near);
                        if (c != null) cl.add(c);
                    }
                }
                JsonObject o = new JsonObject();
                if (!cl.isEmpty()) {
                    o.addProperty("block", b.state);
                    o.addProperty("next_to", n.state);
                    o.addProperty("offset", dx + " " + dy + " " + dz);
                    o.addProperty("first_at", x + " " + y + " " + z);
                    o.addProperty("times", 1);
                    o.add("flicker", clashJson(cl));
                }
                seen.put(key, o);
            }
        }
        JsonArray out = new JsonArray();
        for (JsonObject o : seen.values()) if (o.has("block")) out.add(o);
        return out;
    }

    static boolean culled(Scene sc, Baked b, Quad q, int x, int y, int z) {
        if (q.cull < 0) return false;
        int[] c = DIRS[q.cull];
        Baked n = sc.get(x + c[0], y + c[1], z + c[2]);
        return n != null && (n.solid || n == b && b.glassy);
    }

    // ----------------------------------------------------------------------------------------------------------- jobs

    static void sheet(Assets assets, JsonObject job) throws IOException {
        int cell = job.has("cell") ? job.get("cell").getAsInt() : 200, cols = job.has("cols") ? job.get("cols").getAsInt() : 8, text = 30;
        Baker baker = new Baker(assets);
        List<String[]> items = new ArrayList<>();
        // "sets": [{"name": ..., "blocks": [["state", x, y, z], ...]}]: small groups of blocks, one a cell.
        List<JsonArray> sets = new ArrayList<>();
        if (job.has("sets")) for (JsonElement e : job.getAsJsonArray("sets")) {
            items.add(new String[] {"", e.getAsJsonObject().get("name").getAsString()});
            sets.add(e.getAsJsonObject().getAsJsonArray("blocks"));
        }
        else if (job.has("states")) for (JsonElement e : job.getAsJsonArray("states")) items.add(new String[] {e.getAsString(), e.getAsString()});
        else for (String b : blocks(assets, job.get("blocks").getAsString())) {
            Map<String, String> looks = looks(assets, b);
            for (Map.Entry<String, String> l : looks.entrySet()) items.add(new String[] {l.getValue(), l.getValue()});
        }
        int from = job.has("skip") ? job.get("skip").getAsInt() : 0, most = job.has("limit") ? job.get("limit").getAsInt() : Integer.MAX_VALUE;
        System.out.println(items.size() + " looks");
        items = items.subList(Math.min(from, items.size()), Math.min(items.size(), (int) Math.min(Integer.MAX_VALUE, (long) from + most)));
        int rows = Math.max(1, (items.size() + cols - 1) / cols);
        BufferedImage out = new BufferedImage(cols * cell, rows * (cell + text), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x8C9296));
        g.fillRect(0, 0, out.getWidth(), out.getHeight());
        g.setFont(new Font("Microsoft YaHei", Font.PLAIN, 11));
        for (int i = 0; i < items.size(); i++) {
            Scene sc = new Scene(assets, baker);
            if (sets.isEmpty()) sc.put(0, 0, 0, items.get(i)[0]);
            else for (JsonElement e : sets.get(from + i)) {
                JsonArray a = e.getAsJsonArray();
                sc.put(a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt(), a.get(0).getAsString());
            }
            sc.freeze(false);
            View v = view(job);
            v.width = v.height = cell;
            v.ortho = true;
            v.light = false;
            v.clear = true;
            v.yaw = job.has("yaw") ? job.get("yaw").getAsDouble() : 30;
            v.pitch = job.has("pitch") ? job.get("pitch").getAsDouble() : 25;
            fit(sc, v, 14);
            v.scale = Math.min(v.scale, cell * 0.62);
            int x = i % cols * cell, y = i / cols * (cell + text);
            g.setColor((i % cols + i / cols) % 2 == 0 ? new Color(0x868C90) : new Color(0x959BA0));
            g.fillRect(x, y, cell, cell + text);
            g.drawImage(draw(sc, v), x, y, null);
            g.setColor(Color.WHITE);
            String s = items.get(i)[1], n = path(s.indexOf('[') < 0 ? s : s.substring(0, s.indexOf('['))), p = s.indexOf('[') < 0 ? "" : s.substring(s.indexOf('[')).replace("facing=", "").replace("waterlogged=false", "");
            g.drawString((from + i) + " " + n, x + 3, y + cell + 11);
            g.setColor(new Color(0xE6E0B0));
            g.drawString(p.length() > cell / 6 ? p.substring(0, cell / 6) : p, x + 3, y + cell + 24);
        }
        g.dispose();
        save(out, job.get("out").getAsString());
    }

    static void save(BufferedImage im, String path) throws IOException {
        Path p = Path.of(path);
        if (p.getParent() != null) Files.createDirectories(p.getParent());
        if (path.endsWith(".jpg")) {
            BufferedImage rgb = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.createGraphics().drawImage(im, 0, 0, null);
            ImageIO.write(rgb, "jpg", p.toFile());
        } else ImageIO.write(im, "png", p.toFile());
        System.out.println("wrote " + path);
    }

    static View view(JsonObject o) {
        View v = new View();
        if (o.has("width")) v.width = o.get("width").getAsInt();
        if (o.has("height")) v.height = o.get("height").getAsInt();
        if (o.has("ss")) v.ss = o.get("ss").getAsInt();
        if (o.has("threads")) v.threads = o.get("threads").getAsInt();
        if (o.has("fov")) v.fov = o.get("fov").getAsDouble();
        if (o.has("eye")) v.eye = Baker.vec(o.getAsJsonArray("eye"));
        if (o.has("look")) v.look = Baker.vec(o.getAsJsonArray("look"));
        if (o.has("ambient")) v.ambient = o.get("ambient").getAsDouble();
        if (o.has("light")) v.light = o.get("light").getAsBoolean();
        if (o.has("fog")) { double[] f = {o.getAsJsonArray("fog").get(0).getAsDouble(), o.getAsJsonArray("fog").get(1).getAsDouble()}; v.fogStart = f[0]; v.fogEnd = f[1]; }
        if (o.has("sun")) v.sun = unit(Baker.vec(o.getAsJsonArray("sun")));
        if (o.has("clear")) v.clear = o.get("clear").getAsBoolean();
        if (o.has("sky")) { v.skyTop = 0xFF000000 | Integer.parseInt(o.getAsJsonArray("sky").get(0).getAsString(), 16); v.skyLow = 0xFF000000 | Integer.parseInt(o.getAsJsonArray("sky").get(1).getAsString(), 16); }
        if (o.has("mode")) v.mode = Mode.valueOf(o.get("mode").getAsString().toUpperCase(java.util.Locale.ROOT));
        if (o.has("yaw")) { v.ortho = true; v.yaw = o.get("yaw").getAsDouble(); v.pitch = o.has("pitch") ? o.get("pitch").getAsDouble() : 30; }
        if (o.has("grass")) v.grass = Integer.parseInt(o.get("grass").getAsString(), 16);
        if (o.has("leaves")) v.leaves = Integer.parseInt(o.get("leaves").getAsString(), 16);
        return v;
    }

    static void scene(Assets assets, Baker baker, JsonObject job) throws IOException {
        scene(assets, baker, job, null);
    }

    static void scene(Assets assets, Baker baker, JsonObject job, Lighting lighting) throws IOException {
        // One scene, any number of pictures of it; a picture with a cut of its own needs the scene built again.
        Map<String, Scene> built = new HashMap<>();
        for (JsonElement e : job.getAsJsonArray("shots")) {
            JsonObject shot = e.getAsJsonObject();
            String cut = shot.has("cut") ? shot.get("cut").toString() : "";
            Scene sc = built.get(cut);
            if (sc == null) {
                sc = new Scene(assets, baker);
                if (shot.has("cut")) {
                    // Only what lies in this box is drawn: [[x0,y0,z0],[x1,y1,z1]], both ends in.
                    double[] lo = Baker.vec(shot.getAsJsonArray("cut").get(0).getAsJsonArray()), hi = Baker.vec(shot.getAsJsonArray("cut").get(1).getAsJsonArray());
                    sc.clipLo = lo;
                    sc.clipHi = new double[] {hi[0] + 1, hi[1] + 1, hi[2] + 1};
                }
                for (JsonElement s : job.getAsJsonArray("scene")) sc.add(s.getAsJsonObject());
                sc.freeze(true);
                built.put(cut, sc);
                if (cut.isEmpty() || built.size() == 1) System.out.println("scene " + (sc.x0 + 3) + " " + (sc.y0 + 3) + " " + (sc.z0 + 3) + " to " + (sc.x1 - 3) + " " + (sc.y1 - 3) + " " + (sc.z1 - 3) + (sc.pieces.size() > 1 ? ", " + sc.pieces.size() + " pieces" : ""));
            }
            if (shot.has("pieces")) for (String p : sc.pieces.keySet()) System.out.println("  " + p);
            if (shot.has("clashes")) {
                JsonArray c = sceneClashes(sc, 0.003);
                write(Path.of(shot.get("clashes").getAsString()), c);
                System.out.println(c.size() + " pairs of neighbours that flicker -> " + shot.get("clashes").getAsString());
            }
            if (!shot.has("out")) continue;
            View v = view(shot);
            v.lighting = lighting;
            if (v.ortho) {
                if (shot.has("scale")) {
                    v.scale = shot.get("scale").getAsDouble();
                    v.centre = Baker.vec(shot.getAsJsonArray("centre"));
                } else fit(sc, v, 10);
            }
            save(draw(sc, v), shot.get("out").getAsString());
        }
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        JsonObject job = JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
        List<Path> roots = new ArrayList<>(), jars = new ArrayList<>();
        if (job.has("roots")) for (JsonElement r : job.getAsJsonArray("roots")) roots.add(Path.of(r.getAsString()));
        else roots.add(Path.of(System.getProperty("preview.root", ".")));
        if (job.has("jars")) for (JsonElement r : job.getAsJsonArray("jars")) jars.add(Path.of(r.getAsString()));
        jars.add(Path.of(System.getProperty("preview.game")));
        Assets assets = new Assets(roots, jars);
        if (job.has("audit")) audit(assets, job.get("audit").getAsString(), Path.of(job.get("out").getAsString()), job.has("near") ? job.get("near").getAsDouble() : 0.003);
        else if (job.has("openings")) Openings.run(assets, job, Path.of(System.getProperty("preview.root", ".")));
        else if (job.has("scene")) scene(assets, new Baker(assets), job);
        else sheet(assets, job);
        if (!MISSING.isEmpty()) System.out.println("missing: " + MISSING);
    }
}
