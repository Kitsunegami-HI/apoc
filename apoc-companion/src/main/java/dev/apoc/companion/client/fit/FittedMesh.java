package dev.apoc.companion.client.fit;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * An armour or gear model put onto a companion: each vertex of the player-shaped model moved to where that spot of the
 * player's body is on hers ({@link BodyFit}) and tied to the one or two of her bones there, so it moves with them, a bent
 * knee bending the trousers. Faces that run along a limb are cut into short slices first, so that they can bend.
 */
public final class FittedMesh {
    /** The longest slice a face along a limb is cut into, as a share of the limb. */
    private static final float SLICE = 1 / 16F;

    private final float[] pos, uv, weight, normal;
    private final int[] bones;
    private final int quads;
    private final List<Hull> hulls;

    /** A cube of the model as placed on her: its eight corners, the bone it is mostly on and the player part it came from, for {@link Covers}. */
    public record Hull(float[] corners, int bone, PlayerPart part) {}

    private FittedMesh(float[] pos, float[] uv, int[] bones, float[] weight, float[] normal, int quads, List<Hull> hulls) {
        this.pos = pos;
        this.uv = uv;
        this.bones = bones;
        this.weight = weight;
        this.normal = normal;
        this.quads = quads;
        this.hulls = hulls;
    }

    public List<Hull> hulls() {
        return hulls;
    }

    public int quads() {
        return quads;
    }

    /**
     * Puts the parts' cubes on her. Each part is taken at its rest pose, and only the cubes of parts that are visible
     * (the part and every part on the way down to the cube).
     */
    public static FittedMesh build(Map<PlayerPart, List<ModelPart>> parts, BodyFit fit, Map<String, Integer> boneIndex) {
        Builder b = new Builder(fit, boneIndex);
        for (Map.Entry<PlayerPart, List<ModelPart>> e : parts.entrySet()) {
            for (ModelPart root : e.getValue()) {
                if (!root.visible) continue;
                root.resetPose();
                root.visit(new PoseStack(), (pose, path, index, cube) -> {
                    if (!visible(root, path)) return;
                    b.cube(e.getKey(), pose, cube);
                });
            }
        }
        return b.build();
    }

    private static boolean visible(ModelPart root, String path) {
        ModelPart p = root;
        for (String step : path.split("/")) {
            if (step.isEmpty()) continue;
            if (!p.hasChild(step)) return true;
            p = p.getChild(step);
            if (!p.visible || p.skipDraw) return false;
        }
        return true;
    }

    /**
     * Writes the mesh to {@code buffer}, each vertex where its bones are now: {@code poses} holds each of her bones'
     * pose (by the rig's bone order), as her renderer had it when it drew that bone.
     */
    public void render(PoseStack.Pose[] poses, VertexConsumer buffer, int light, int overlay, int colour) {
        Vector3f a = new Vector3f(), b = new Vector3f(), n = new Vector3f();
        for (int q = 0; q < quads; q++) {
            int first = q * 4;
            PoseStack.Pose main = poses[bones[first * 2]];
            if (main == null) continue;
            n.set(normal[q * 3], normal[q * 3 + 1], normal[q * 3 + 2]);
            main.normal().transform(n).normalize();
            for (int k = 0; k < 4; k++) {
                int v = first + k;
                PoseStack.Pose pa = poses[bones[v * 2]], pb = poses[bones[v * 2 + 1]];
                float w = weight[v];
                a.set(pos[v * 3] / 16, pos[v * 3 + 1] / 16, pos[v * 3 + 2] / 16);
                if (pa == null) continue;
                if (w > 0 && pb != null) {
                    b.set(a);
                    pb.pose().transformPosition(b);
                    pa.pose().transformPosition(a);
                    a.lerp(b, w);
                } else {
                    pa.pose().transformPosition(a);
                }
                buffer.addVertex(a.x, a.y, a.z, colour, uv[v * 2], uv[v * 2 + 1], overlay, light, n.x, n.y, n.z);
            }
        }
    }

    /** Places vertices and cuts faces. */
    private static final class Builder {
        final BodyFit fit;
        final Map<String, Integer> boneIndex;
        final FloatArrayList pos = new FloatArrayList(), uv = new FloatArrayList(), weight = new FloatArrayList(), normal = new FloatArrayList();
        final IntArrayList bones = new IntArrayList();
        final List<Hull> hulls = new ArrayList<>();
        final BodyFit.Placed placed = new BodyFit.Placed();

        Builder(BodyFit fit, Map<String, Integer> boneIndex) {
            this.fit = fit;
            this.boneIndex = boneIndex;
        }

        void cube(PlayerPart part, PoseStack.Pose pose, ModelPart.Cube cube) {
            Recorder recorder = new Recorder();
            cube.compile(pose, recorder, 0, 0, -1);
            float[] v = recorder.vertices.toFloatArray();
            for (int q = 0; q + 32 <= v.length; q += 32) face(part, v, q);
            hulls.add(hull(part, pose, v));
        }

        /**
         * A face (four vertices of x, y, z, u, v and the normal, in the model's space, in blocks): cut along the limb if it
         * runs along it, then placed. The normal is the face's, stood up as its vertices are.
         */
        void face(PlayerPart part, float[] v, int at) {
            float[][] p = new float[4][];
            for (int k = 0; k < 4; k++) {
                int i = at + k * 8;
                float[] s = stood(v[i], v[i + 1], v[i + 2]);
                p[k] = new float[] {s[0], s[1], s[2], v[i + 3], v[i + 4]};
            }
            float nx = -v[at + 5], ny = -v[at + 6], nz = v[at + 7];
            // Cut along whichever pair of opposite edges runs further down the part, so slices lie across the limb.
            float span01 = Math.abs(t(part, p[1][1]) - t(part, p[0][1])), span03 = Math.abs(t(part, p[3][1]) - t(part, p[0][1]));
            boolean along01 = span01 >= span03;
            float span = Math.max(span01, span03);
            int slices = part.region() == PlayerPart.HEAD ? 1 : Math.max(1, (int) Math.ceil(span / SLICE));
            for (int s = 0; s < slices; s++) {
                float f0 = s / (float) slices, f1 = (s + 1) / (float) slices;
                float[][] corners = along01
                        ? new float[][] {mix(p[0], p[1], f0), mix(p[0], p[1], f1), mix(p[3], p[2], f1), mix(p[3], p[2], f0)}
                        : new float[][] {mix(p[0], p[3], f0), mix(p[1], p[2], f0), mix(p[1], p[2], f1), mix(p[0], p[3], f1)};
                quad(part, corners, nx, ny, nz);
            }
        }

        void quad(PlayerPart part, float[][] c, float nx, float ny, float nz) {
            for (int k = 0; k < 4; k++) {
                place(part, c[k][0], c[k][1], c[k][2]);
                pos.add(placed.x);
                pos.add(placed.y);
                pos.add(placed.z);
                uv.add(c[k][3]);
                uv.add(c[k][4]);
                bones.add(index(placed.boneA));
                bones.add(index(placed.boneB));
                weight.add(placed.weightB);
            }
            normal.add(nx);
            normal.add(ny);
            normal.add(nz);
        }

        /**
         * The cube as placed on her, from the vertices it wrote (they include how much it is grown, which its own bounds
         * do not): its box in its own frame, the pose undone, then each corner placed.
         */
        Hull hull(PlayerPart part, PoseStack.Pose pose, float[] v) {
            Matrix4f local = new Matrix4f(pose.pose()).invert();
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            Vector3f p = new Vector3f();
            for (int i = 0; i + 8 <= v.length; i += 8) {
                local.transformPosition(v[i], v[i + 1], v[i + 2], p);
                min[0] = Math.min(min[0], p.x); min[1] = Math.min(min[1], p.y); min[2] = Math.min(min[2], p.z);
                max[0] = Math.max(max[0], p.x); max[1] = Math.max(max[1], p.y); max[2] = Math.max(max[2], p.z);
            }
            float[] corners = new float[24];
            int[] count = new int[boneIndex.size()];
            for (int k = 0; k < 8; k++) {
                p.set((k & 1) == 0 ? min[0] : max[0], (k & 2) == 0 ? min[1] : max[1], (k & 4) == 0 ? min[2] : max[2]);
                pose.pose().transformPosition(p);
                float[] s = stood(p.x, p.y, p.z);
                place(part, s[0], s[1], s[2]);
                corners[k * 3] = placed.x;
                corners[k * 3 + 1] = placed.y;
                corners[k * 3 + 2] = placed.z;
                count[index(placed.weightB > 0.5F ? placed.boneB : placed.boneA)]++;
            }
            int bone = 0;
            for (int i = 1; i < count.length; i++) if (count[i] > count[bone]) bone = i;
            return new Hull(corners, bone, part);
        }

        /** A point of the player model's space (blocks, y down) as vanilla's renderer stands it (sixteenths, y up). */
        static float[] stood(float x, float y, float z) {
            return new float[] {-x * 16, PlayerPart.STAND - y * 16, z * 16};
        }

        static float t(PlayerPart part, float y) {
            return (part.top - y) / (part.top - part.bottom);
        }

        void place(PlayerPart part, float x, float y, float z) {
            float t = t(part, y);
            float overTop = Math.max(0, y - part.top), overBottom = Math.max(0, part.bottom - y);
            float cx = (part.minX + part.maxX) / 2, hx = (part.maxX - part.minX) / 2;
            float cz = (part.minZ + part.maxZ) / 2, hz = (part.maxZ - part.minZ) / 2;
            float u = (x - cx) / hx, w = (z - cz) / hz;
            float overX = Math.abs(u) > 1 ? Math.signum(u) * (Math.abs(u) - 1) * hx : 0;
            float overZ = Math.abs(w) > 1 ? Math.signum(w) * (Math.abs(w) - 1) * hz : 0;
            fit.place(part, Mth.clamp(t, 0, 1), overTop, overBottom, Mth.clamp(u, -1, 1), Mth.clamp(w, -1, 1), overX, overZ, placed);
        }

        int index(String bone) {
            Integer i = boneIndex.get(bone);
            if (i == null) throw new IllegalStateException("no bone " + bone);
            return i;
        }

        static float[] mix(float[] a, float[] b, float f) {
            float[] out = new float[a.length];
            for (int i = 0; i < a.length; i++) out[i] = Mth.lerp(f, a[i], b[i]);
            return out;
        }

        FittedMesh build() {
            return new FittedMesh(pos.toFloatArray(), uv.toFloatArray(), bones.toIntArray(), weight.toFloatArray(), normal.toFloatArray(),
                    pos.size() / 12, List.copyOf(hulls));
        }
    }

    /** Takes down what a cube writes: position and normal (in the model's space, since the pose was the model's) and texture point. */
    private static final class Recorder implements VertexConsumer {
        final FloatArrayList vertices = new FloatArrayList();

        @Override
        public void addVertex(float x, float y, float z, int colour, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            vertices.add(x);
            vertices.add(y);
            vertices.add(z);
            vertices.add(u);
            vertices.add(v);
            vertices.add(nx);
            vertices.add(ny);
            vertices.add(nz);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
