package dev.apoc.companion.client.wet;

import com.google.gson.JsonObject;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.client.wet.Wetness.Material;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.util.GsonHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Bound once per reload. Decals have face-local coordinates independent of the (often shared) skin texel. */
public final class WetProfile {
    public enum Response { CURL, TWINS, BREEZE, FOX, LOP, RETRIEVER, GLIDER }

    public record Surface(Material material, int band, int tint, float variation) {}
    public record Mark(float u, float v, float width, float height, int sprite, float seed, boolean swap, boolean flip) {}
    public record Section(Quaternionf rotation, Quaternionf inverse, int band) {}
    public final Response response;
    public final int shine;
    public final float taper;
    public final Map<GeoQuad, WetMask.Tile[]> tiles = new IdentityHashMap<>();
    public final Map<GeoCube, Surface> surfaces = new IdentityHashMap<>();
    public final Map<GeoQuad, Mark> marks = new IdentityHashMap<>();
    public final Map<GeoQuad, Mark> highlights = new IdentityHashMap<>();
    public final Map<GeoBone, Section> sections = new IdentityHashMap<>();
    private static final Set<String> HEAD = Set.of("Hair", "Ear", "LooseWaves");

    private WetProfile(JsonObject o) {
        if (GsonHelper.getAsFloat(o, "version") != 1) throw new IllegalArgumentException("wetness version");
        response = Response.valueOf(GsonHelper.getAsString(o, "response").toUpperCase(Locale.ROOT));
        shine = rgb(o, "shine");
        taper = GsonHelper.getAsFloat(o, "tailWidth");
        if (!(taper >= .75F && taper <= 1)) throw new IllegalArgumentException("tailWidth");
    }

    private static int rgb(JsonObject o, String key) {
        String hex = GsonHelper.getAsString(o, key);
        if (!hex.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException(key);
        return Integer.parseInt(hex, 16);
    }

    private static boolean under(GeoBone bone, Set<String> names) {
        for (; bone != null; bone = bone.getParent()) if (names.contains(bone.getName())) return true;
        return false;
    }

    private static Set<GeoCube> select(Rig rig, JsonObject groups) {
        Set<GeoCube> cubes = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        groups.entrySet().forEach(entry -> {
            GeoBone bone = rig.bone(entry.getKey());
            if (bone == null) throw new IllegalArgumentException("unknown skin bone " + entry.getKey());
            for (var i : entry.getValue().getAsJsonArray()) cubes.add(bone.getCubes().get(i.getAsInt()));
        });
        return cubes;
    }

    public static WetProfile read(Rig rig, JsonObject file, @javax.annotation.Nullable WetMask mask) {
        WetProfile result = new WetProfile(file);
        int fabric = rgb(file, "fabric"), fur = rgb(file, "fur");
        Set<GeoCube> exposed = select(rig, GsonHelper.getAsJsonObject(file, "skin"));
        Set<GeoCube> mixed = Set.of();
        Set<Integer> palette = new HashSet<>();
        if (file.has("mixed")) {
            if (mask == null) throw new IllegalArgumentException("mixed surfaces require the outfit texture");
            JsonObject mix = GsonHelper.getAsJsonObject(file, "mixed");
            mixed = select(rig, GsonHelper.getAsJsonObject(mix, "cubes"));
            for (var colour : GsonHelper.getAsJsonArray(mix, "skinRGB")) {
                String hex = colour.getAsString();
                if (!hex.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException("skinRGB");
                palette.add(Integer.parseInt(hex, 16));
            }
            if (palette.isEmpty()) throw new IllegalArgumentException("empty skin palette");
        }
        for (GeoBone b : rig.bones().values()) {
            String name = b.getName();
            boolean tail = name.startsWith("Tail") || name.startsWith("Twin");
            boolean hair = under(b, HEAD);
            if (!hair && (under(b, Set.of("Head")) || name.startsWith("HelmetFit"))) continue;
            if (tail) result.section(b);
            Random random = new Random(7159L * name.hashCode());
            for (GeoCube cube : b.getCubes()) {
                Material m = hair || tail ? Material.FUR : exposed.contains(cube) ? Material.SKIN : Material.FABRIC;
                int tint = m == Material.FUR ? fur : m == Material.SKIN ? 0xffefeb : fabric;
                float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
                for (GeoQuad face : cube.quads()) {
                    if (face == null) continue;
                    for (var v : face.vertices()) {
                        low = Math.min(low, v.position().y());
                        high = Math.max(high, v.position().y());
                    }
                    result.decal(face, m, random);
                }
                int band = Wetness.band((low + high) * 8);
                float variation = .86F + random.nextFloat() * .24F;
                result.surfaces.put(cube, new Surface(m, band, tint, m == Material.SKIN ? 1 : variation));
                if (mixed.contains(cube) && mask != null && m != Material.FUR) {
                    Surface bare = new Surface(Material.SKIN, band, 0xffefeb, 1);
                    Surface cloth = new Surface(Material.FABRIC, band, fabric, variation);
                    for (GeoQuad face : cube.quads()) {
                        if (face != null) result.tiles.put(face, mask.split(face, palette, bare, cloth));
                    }
                }
            }
        }
        return result;
    }

    /** Only the local cuboids shrink. The child bone's frame and the length of every link stay unchanged. */
    private void section(GeoBone b) {
        GeoBone end = b.getChildBones().stream().filter(x -> x.getName().startsWith("Tail") || x.getName().startsWith("Twin")).findFirst().orElse(null);
        GeoBone start = b;
        if (end == null) {
            end = b;
            start = b.getParent();
        }
        if (start == null) return;
        Vector3f direction = new Vector3f(end.getPivotX() - start.getPivotX(), end.getPivotY() - start.getPivotY(),
                end.getPivotZ() - start.getPivotZ());
        if (direction.lengthSquared() < .01F) return;
        Quaternionf rotation = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), direction.normalize());
        sections.put(b, new Section(rotation, new Quaternionf(rotation).conjugate(), Wetness.band(b.getPivotY())));
    }

    private void decal(GeoQuad q, Material m, Random r) {
        var corners = q.vertices();
        Vector3f origin = corners[0].position();
        Vector3f u = new Vector3f(corners[1].position()).sub(origin);
        Vector3f v = new Vector3f(corners[3].position()).sub(origin);
        boolean swap = Math.abs(u.y) > Math.abs(v.y);
        if (swap) {
            Vector3f temp = u;
            u = v;
            v = temp;
        }
        float width = u.length() * 16, height = v.length() * 16;
        if (width < .55F || height < .54F || width * height < 1.15F || q.normal().y < -.9F) return;
        // Broken bands on broad surfaces; leave most small facets quiet.
        boolean skin = m == Material.SKIN;
        if (Math.abs(q.normal().y) < .1F && (skin ? height > 3.5F && width > 1.8F
                : m == Material.FUR ? height > 1.9F && width > 1.15F : width > 3 && height > 1.15F)) {
            float w = skin ? Math.min(.45F, .91F / width) : Math.min(.86F, 3.2F / width);
            float h = skin ? Math.min(.7F, 2.35F / height) : Math.min(.64F, 1.17F / height);
            float x = r.nextBoolean() ? .08F : .92F - w;
            float y = r.nextFloat() * (1 - h) * .73F;
            if (m != Material.FUR || x < .2F && r.nextBoolean())
                highlights.put(q, new Mark(x, y, w, h, skin ? 3 : 2, .5F, swap, v.y > 0));
        }
        float chance = m == Material.FUR ? .43F : m == Material.FABRIC ? .66F : .93F;
        if (r.nextFloat() > chance) return;
        float seed = r.nextFloat();
        boolean glint = seed < (m == Material.FUR ? .64F : .37F);
        int sprite = glint ? (m == Material.FUR ? 2 : 1) : 0;
        float w = Math.min(.84F, (glint ? 1.88F : .53F + r.nextFloat() * .27F) / width);
        float h = Math.min(.8F, (glint ? .78F : w * width * 1.35F) / height);
        marks.put(q, new Mark((1 - w) * r.nextFloat(), (1 - h) * (.12F + .72F * r.nextFloat()), w, h,
                sprite, seed, swap, v.y > 0));
    }
}
