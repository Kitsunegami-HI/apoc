package dev.apoc.companion.client.fit;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Which of her cubes not to draw under what she wears, worked out at rest from the shapes and their textures, so nothing
 * is written per character or per piece. Only three things of hers are ever hidden, as only they poke through armour
 * built round her body (the lead, 2026-12-17); the rest of her stays inside it, or may show through:
 * <ul>
 * <li>Her hair (the bone {@code Hair} and its children), under what is in her head slot: a hair cube that lies across a
 * painted face of it (within the face) and is mostly on the inside of it. So the crown under a helmet goes, and hair
 * hanging out from under the rim stays, even where it touches the rim. A mask or goggles hide no hair. Hair under a bone
 * named {@code HelmetFit…} is her model's own to tuck in ({@link #HELMET_FIT}), and left alone here.</li>
 * <li>Her chest and top (the cubes of {@code UpperBody}'s children, not her arms' or head's), under what is worn on the
 * body: a cube that lies across a painted face of it. A child bone named {@code ChestFit…} holds trim such as a bow
 * sitting entirely in front of the plate. Its cubes go with the top when any of the parent's own cubes is covered.
 * A {@code TopTrim…} subtree can instead move with another joint while sharing {@code FieldTop}'s coverage.</li>
 * <li>Her animal ears (a bone {@code Ear} or {@code Ears} and theirs): whenever something is drawn in her head slot.</li>
 * </ul>
 * Faces are taken in the slices a limb's faces are cut into, and count only where their texture is painted (armour models
 * are whole boxes, their textures mostly clear). Her face, body, arms, legs, tail and the clothes on them are never hidden.
 */
public final class Covers {
    private static final Set<String> FACE = Set.of("Eyes", "Eyelid", "Mouth");
    private static final Set<String> EARS = Set.of("Ear", "Ears");
    /**
     * The start of the names of the bones her model tucks in under a helmet itself (the companion spec, section 2): hair
     * that stands out in front of where a helmet goes, moved in or hidden by her clip {@code gear_helmet} while something
     * is on her head. They and theirs are never hidden here.
     */
    public static final String HELMET_FIT = "HelmetFit";
    /** How far a cube must reach past a face's plane, either way, to lie across it, in model units. */
    private static final float MARGIN = 0.05F;

    /** A piece worn: its mesh and the textures laid on it (none: painted all over). */
    public record Covering(FittedMesh mesh, List<TextureMask> masks) {}

    /** What of hers a cube is, as far as hiding goes. */
    private enum Kind { HAIR, CHEST }

    /** One of her cubes that may be hidden: its corners at rest in her model's space, its middle, and what it is. */
    private record Cube(GeoCube cube, Vector3f[] corners, Vector3f middle, Kind kind) {}

    private final List<Cube> cubes = new ArrayList<>();
    private final List<GeoBone> chestTrim = new ArrayList<>();
    private final List<GeoCube> linkedTrim = new ArrayList<>();
    private final @Nullable GeoBone fieldTop;
    private final Matrix4f[] rest;
    private final Set<GeoCube> ears = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Her cubes at rest, ready to be tested against pieces. */
    public Covers(Rig rig, Map<String, Integer> boneIndex) {
        fieldTop = rig.bone("FieldTop");
        Map<String, Matrix4f> rest = restMatrices(rig);
        this.rest = new Matrix4f[boneIndex.size()];
        for (Map.Entry<String, Integer> e : boneIndex.entrySet()) this.rest[e.getValue()] = rest.getOrDefault(e.getKey(), new Matrix4f());
        for (GeoBone top : rig.model().topLevelBones()) collect(top, rest, null, false, false, false);
    }

    /**
     * @param kind   what the bone's cubes are, from the bones above it
     * @param chest  under {@code UpperBody}
     */
    private void collect(GeoBone bone, Map<String, Matrix4f> rest, @Nullable Kind kind, boolean chest, boolean face, boolean ear) {
        String name = bone.getName();
        if (name.startsWith("TopTrim")) includeTrim(bone);
        face |= FACE.contains(name);
        ear |= EARS.contains(name);
        Kind own = kind;
        if (name.equals("Hair")) kind = own = Kind.HAIR;
        else if (name.equals("Arm") || name.equals("AllHead") || name.startsWith(HELMET_FIT)) { chest = false; own = kind = null; }
        else if (name.equals("UpperBody")) { chest = true; own = null; }
        else if (chest && kind == null) own = Kind.CHEST;
        if (chest && !name.equals("UpperBody") && kind == null) kind = Kind.CHEST;
        if (own == Kind.CHEST && name.startsWith("ChestFit") && bone.getParent() != null) chestTrim.add(bone);
        Matrix4f m = rest.get(name);
        for (GeoCube cube : bone.getCubes()) {
            if (ear) ears.add(cube);
            if (face || own == null) continue;
            Matrix4f c = new Matrix4f(m).mul(cubeMatrix(cube));
            List<Vector3f> corners = new ArrayList<>();
            Vector3f middle = new Vector3f();
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices()) {
                    Vector3f p = c.transformPosition(new Vector3f(v.position()).mul(16));
                    corners.add(p);
                    middle.add(p);
                }
            }
            if (corners.isEmpty()) continue;
            middle.div(corners.size());
            cubes.add(new Cube(cube, corners.toArray(Vector3f[]::new), middle, own));
        }
        for (GeoBone child : bone.getChildBones()) collect(child, rest, kind, chest, face, ear);
    }

    private void includeTrim(GeoBone bone) {
        linkedTrim.addAll(bone.getCubes());
        for (GeoBone child : bone.getChildBones()) includeTrim(child);
    }

    /** Her cubes to leave out under {@code worn}, and her ears if {@code headGear}. */
    public Set<GeoCube> hidden(List<Covering> worn, boolean headGear) {
        Set<GeoCube> out = Collections.newSetFromMap(new IdentityHashMap<>());
        if (headGear) out.addAll(ears);
        Vector3f c0 = new Vector3f(), c1 = new Vector3f(), c3 = new Vector3f(), d = new Vector3f(), outward = new Vector3f();
        for (Covering covering : worn) {
            FittedMesh mesh = covering.mesh();
            for (int q = 0; q < mesh.quads(); q++) {
                PlayerPart part = mesh.part(q);
                Kind target = part == PlayerPart.HAT ? Kind.HAIR : part == PlayerPart.BODY ? Kind.CHEST : null;
                if (target == null || !painted(covering, q)) continue;
                mesh.restCorner(q, 0, rest, c0);
                mesh.restCorner(q, 1, rest, c1);
                mesh.restCorner(q, 3, rest, c3);
                Vector3f a1 = new Vector3f(c1).sub(c0), a2 = new Vector3f(c3).sub(c0);
                float l1 = a1.length(), l2 = a2.length();
                if (l1 < 1e-4F || l2 < 1e-4F) continue;
                a1.div(l1);
                a2.div(l2);
                Vector3f n = new Vector3f(a1).cross(a2);
                if (n.lengthSquared() < 1e-8F) continue;
                n.normalize();
                mesh.restNormal(q, rest, outward);
                for (Cube cube : cubes) {
                    if (cube.kind() != target || out.contains(cube.cube())) continue;
                    float near = Float.MAX_VALUE, far = -Float.MAX_VALUE, s0 = Float.MAX_VALUE, s1 = -Float.MAX_VALUE, t0 = Float.MAX_VALUE, t1 = -Float.MAX_VALUE;
                    for (Vector3f corner : cube.corners()) {
                        corner.sub(c0, d);
                        float h = d.dot(n), s = d.dot(a1), t = d.dot(a2);
                        near = Math.min(near, h); far = Math.max(far, h);
                        s0 = Math.min(s0, s); s1 = Math.max(s1, s);
                        t0 = Math.min(t0, t); t1 = Math.max(t1, t);
                    }
                    boolean across = near < -MARGIN && far > MARGIN;
                    boolean within = s1 > MARGIN && s0 < l1 - MARGIN && t1 > MARGIN && t0 < l2 - MARGIN;
                    // Hair goes only where it is mostly inside what covers it: its middle is behind the face.
                    boolean mostlyInside = target != Kind.HAIR || cube.middle().sub(c0, d).dot(outward) < 0;
                    if (across && within && mostlyInside) out.add(cube.cube());
                }
            }
        }
        if (!linkedTrim.isEmpty() && fieldTop != null && fieldTop.getCubes().stream().anyMatch(out::contains)) out.addAll(linkedTrim);
        for (GeoBone trim : chestTrim) {
            if (trim.getParent().getCubes().stream().anyMatch(out::contains)) out.addAll(trim.getCubes());
        }
        return out;
    }

    private static boolean painted(Covering covering, int quad) {
        if (covering.masks().isEmpty()) return true;
        float[] r = covering.mesh().uvRect(quad);
        for (TextureMask mask : covering.masks()) if (mask.painted(r[0], r[1], r[2], r[3])) return true;
        return false;
    }

    /** A cube's own turn about its pivot, in model units. */
    public static Matrix4f cubeMatrix(GeoCube cube) {
        Vec3 r = cube.rotation(), pivot = cube.pivot();
        Matrix4f m = new Matrix4f();
        if (r.x == 0 && r.y == 0 && r.z == 0) return m;
        return m.translate((float) pivot.x, (float) pivot.y, (float) pivot.z)
                .rotateZYX((float) r.z, (float) r.y, (float) r.x)
                .translate((float) -pivot.x, (float) -pivot.y, (float) -pivot.z);
    }

    /** Each bone's rest transform, model units: its parents', then its own rest turn about its pivot. */
    public static Map<String, Matrix4f> restMatrices(Rig rig) {
        Map<String, Matrix4f> out = new HashMap<>();
        for (GeoBone top : rig.model().topLevelBones()) rest(rig, top, new Matrix4f(), out);
        return out;
    }

    private static void rest(Rig rig, GeoBone bone, Matrix4f parent, Map<String, Matrix4f> out) {
        float[] r = rig.rest(bone.getName());
        Matrix4f m = new Matrix4f(parent);
        if (r[0] != 0 || r[1] != 0 || r[2] != 0) {
            m.translate(bone.getPivotX(), bone.getPivotY(), bone.getPivotZ()).rotateZYX(r[2], r[1], r[0])
                    .translate(-bone.getPivotX(), -bone.getPivotY(), -bone.getPivotZ());
        }
        out.put(bone.getName(), m);
        for (GeoBone child : bone.getChildBones()) rest(rig, child, m, out);
    }
}
