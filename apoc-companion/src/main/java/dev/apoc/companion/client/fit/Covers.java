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
 * is written per character or per piece:
 * <ul>
 * <li>A cube of hers that sticks out through a painted face of a worn piece (it lies across the face's plane, within the
 * face) is hidden: hair under a helmet, her chest under a plate carrier. Faces are taken in the slices a limb's faces are
 * cut into, and a slice counts only where its texture is painted (armour models are whole boxes, their textures mostly
 * clear: vanilla leggings paint only the bottom of the torso). A cube wholly inside a piece stays (it is only seen through
 * its openings, a face through an open helmet), and so does one wholly outside (hair hanging below a helmet's rim).</li>
 * <li>A piece only hides cubes of the same part of her: a helmet her head's, a vest her body's, not an arm that brushes it.</li>
 * <li>Her face (the bones {@code Eyes}, {@code Eyelid}, {@code Mouth} and theirs) is never hidden this way.</li>
 * <li>Anything on her head (the head slot) hides her animal ears, if she has them (a bone {@code Ear} or {@code Ears} and
 * theirs), whether or not they stick out of it.</li>
 * </ul>
 */
public final class Covers {
    private static final Set<String> FACE = Set.of("Eyes", "Eyelid", "Mouth");
    private static final Set<String> EARS = Set.of("Ear", "Ears");
    /** How far a cube must reach past a face's plane, either way, to lie across it, in model units. */
    private static final float MARGIN = 0.05F;

    /** A piece worn: its mesh and the textures laid on it (none: painted all over). */
    public record Covering(FittedMesh mesh, List<TextureMask> masks) {}

    /** One of her cubes at rest: its corners in her model's space, and the part of her it belongs to. */
    private record Cube(GeoCube cube, Vector3f[] corners, @Nullable PlayerPart part) {}

    private final List<Cube> cubes = new ArrayList<>();
    private final Matrix4f[] rest;
    private final Set<GeoCube> ears = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Her cubes at rest, ready to be tested against pieces. */
    public Covers(Rig rig, Map<String, Integer> boneIndex) {
        Map<String, Matrix4f> rest = restMatrices(rig);
        this.rest = new Matrix4f[boneIndex.size()];
        for (Map.Entry<String, Integer> e : boneIndex.entrySet()) this.rest[e.getValue()] = rest.getOrDefault(e.getKey(), new Matrix4f());
        for (GeoBone top : rig.model().topLevelBones()) collect(top, rest, null, false, false);
    }

    private void collect(GeoBone bone, Map<String, Matrix4f> rest, @Nullable PlayerPart part, boolean face, boolean ear) {
        part = switch (bone.getName()) {
            case "AllHead", "Head" -> PlayerPart.HEAD;
            case "UpBody", "UpperBody", "DownBody", "AllBody" -> part == null ? PlayerPart.BODY : part;
            case "LeftArm" -> PlayerPart.LEFT_ARM;
            case "RightArm" -> PlayerPart.RIGHT_ARM;
            case "LeftLeg" -> PlayerPart.LEFT_LEG;
            case "RightLeg" -> PlayerPart.RIGHT_LEG;
            default -> part;
        };
        face |= FACE.contains(bone.getName());
        ear |= EARS.contains(bone.getName());
        Matrix4f m = rest.get(bone.getName());
        for (GeoCube cube : bone.getCubes()) {
            if (ear) ears.add(cube);
            if (face) continue;
            Matrix4f c = new Matrix4f(m).mul(cubeMatrix(cube));
            List<Vector3f> corners = new ArrayList<>();
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices()) corners.add(c.transformPosition(new Vector3f(v.position()).mul(16)));
            }
            cubes.add(new Cube(cube, corners.toArray(Vector3f[]::new), part));
        }
        for (GeoBone child : bone.getChildBones()) collect(child, rest, part, face, ear);
    }

    /** Her cubes to leave out under {@code worn}, and her ears if {@code headGear}. */
    public Set<GeoCube> hidden(List<Covering> worn, boolean headGear) {
        Set<GeoCube> out = Collections.newSetFromMap(new IdentityHashMap<>());
        if (headGear) out.addAll(ears);
        Vector3f c0 = new Vector3f(), c1 = new Vector3f(), c3 = new Vector3f(), d = new Vector3f();
        for (Covering covering : worn) {
            FittedMesh mesh = covering.mesh();
            for (int q = 0; q < mesh.quads(); q++) {
                if (!painted(covering, q)) continue;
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
                PlayerPart region = mesh.region(q);
                for (Cube cube : cubes) {
                    if (cube.part() != region || out.contains(cube.cube())) continue;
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
                    if (across && within) out.add(cube.cube());
                }
            }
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
