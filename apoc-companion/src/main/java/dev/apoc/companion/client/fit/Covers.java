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
 * Which of her cubes not to draw under what she wears, worked out at rest from shapes alone, so nothing is written per
 * character or per piece:
 * <ul>
 * <li>A cube of hers that sticks out through a worn piece (some corners inside one of its cubes, some outside) is hidden:
 * hair under a helmet, her chest under a plate carrier, a sleeve's cuff under a glove. A cube wholly inside stays (it is
 * only seen through the piece's openings, a face through an open helmet), and so does one wholly outside (hair hanging
 * below a helmet's rim).</li>
 * <li>A piece only hides cubes of the same part of her: a helmet her head's, a vest her body's, not an arm that brushes it.</li>
 * <li>Her face (the bones {@code Eyes}, {@code Eyelid}, {@code Mouth} and theirs) is never hidden this way.</li>
 * <li>Anything on her head (the head slot) hides her animal ears, if she has them (a bone {@code Ear} or {@code Ears} and
 * theirs), whether or not they stick out of it.</li>
 * </ul>
 */
public final class Covers {
    private static final Set<String> FACE = Set.of("Eyes", "Eyelid", "Mouth");
    private static final Set<String> EARS = Set.of("Ear", "Ears");
    /** How far inside a piece's cube a corner must be to count as inside, in model units. */
    private static final float MARGIN = 0.05F;

    /** One of her cubes at rest: its corners in her model's space, and the part of her it belongs to. */
    private record Cube(GeoCube cube, Vector3f[] corners, @Nullable PlayerPart part) {}

    private final List<Cube> cubes = new ArrayList<>();
    private final Map<Integer, Matrix4f> inverseRest = new HashMap<>();
    private final Set<GeoCube> ears = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Her cubes at rest, ready to be tested against pieces. */
    public Covers(Rig rig, Map<String, Integer> boneIndex) {
        Map<String, Matrix4f> rest = restMatrices(rig);
        for (Map.Entry<String, GeoBone> e : rig.bones().entrySet()) {
            Integer index = boneIndex.get(e.getKey());
            if (index != null) inverseRest.put(index, new Matrix4f(rest.get(e.getKey())).invert());
        }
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
    public Set<GeoCube> hidden(List<FittedMesh> worn, boolean headGear) {
        Set<GeoCube> out = Collections.newSetFromMap(new IdentityHashMap<>());
        if (headGear) out.addAll(ears);
        Vector3f p = new Vector3f();
        for (FittedMesh mesh : worn) {
            for (FittedMesh.Hull hull : mesh.hulls()) {
                float[] c = hull.corners();
                float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
                for (int k = 0; k < 8; k++) {
                    minX = Math.min(minX, c[k * 3]); maxX = Math.max(maxX, c[k * 3]);
                    minY = Math.min(minY, c[k * 3 + 1]); maxY = Math.max(maxY, c[k * 3 + 1]);
                    minZ = Math.min(minZ, c[k * 3 + 2]); maxZ = Math.max(maxZ, c[k * 3 + 2]);
                }
                minX += MARGIN; minY += MARGIN; minZ += MARGIN; maxX -= MARGIN; maxY -= MARGIN; maxZ -= MARGIN;
                if (minX >= maxX || minY >= maxY || minZ >= maxZ) continue;
                Matrix4f toHull = inverseRest.get(hull.bone());
                for (Cube cube : cubes) {
                    if (cube.part() != hull.part().region() || out.contains(cube.cube())) continue;
                    int inside = 0;
                    for (Vector3f corner : cube.corners()) {
                        toHull.transformPosition(corner, p);
                        if (p.x > minX && p.x < maxX && p.y > minY && p.y < maxY && p.z > minZ && p.z < maxZ) inside++;
                    }
                    if (inside > 0 && inside < cube.corners().length) out.add(cube.cube());
                }
            }
        }
        return out;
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
