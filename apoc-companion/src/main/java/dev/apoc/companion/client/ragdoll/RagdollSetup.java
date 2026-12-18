package dev.apoc.companion.client.ragdoll;

import static dev.apoc.companion.ragdoll.Maths.add;
import static dev.apoc.companion.ragdoll.Maths.len;
import static dev.apoc.companion.ragdoll.Maths.mul;
import static dev.apoc.companion.ragdoll.Maths.qmul;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static dev.apoc.companion.ragdoll.Maths.sum;
import static dev.apoc.companion.ragdoll.Maths.unit;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Skeleton;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * A model's ragdoll: its settings, its skeleton (the lead's file, or worked out from the bones), and which of the model's
 * bones each body drives. A body turns at its anchor's bone (the chest at {@code UpBody}, the head at {@code AllHead},
 * the rest at their own), its own bone kept at rest under it; the pelvis is carried by the bone over all of the body
 * ({@code AllBody}), which also takes the offset that puts her where she lies.
 */
public final class RagdollSetup {
    /** The bodies, parents first (the lead's order). */
    public static final List<String> BODIES = List.of("DownBody", "UpperBody", "Head", "RightArm", "RightForeArm", "RightHand", "RightLeg",
            "RightLowerLeg", "RightFoot", "LeftArm", "LeftForeArm", "LeftHand", "LeftLeg", "LeftLowerLeg", "LeftFoot");

    public final RagdollConfig config;
    public final Skeleton skeleton;
    /** Whether the skeleton was worked out from the bones (no skeleton file, or one that does not fit the model). */
    public final boolean derived;
    /** The bone that carries the pelvis, and those over it (kept at rest). */
    final String carrier;
    final List<String> overCarrier = new ArrayList<>();
    /** Per body: the bone it turns at; the bones kept at rest from its parent body's bone down to its own; its rest turn from its anchor's bone. */
    final Map<String, String> anchorBone = new LinkedHashMap<>();
    final Map<String, List<String>> atRest = new LinkedHashMap<>();
    final Map<String, double[]> restBelowAnchor = new LinkedHashMap<>();
    /** Her tail's bones, root to tip, and the bone it hangs from; none if her model or settings have no tail. */
    final List<String> tail;
    final @Nullable String tailAnchor;

    private RagdollSetup(RagdollConfig config, Skeleton skeleton, boolean derived, Rig rig) {
        this.config = config;
        this.skeleton = skeleton;
        this.derived = derived;
        for (Skeleton.Segment g : skeleton.segments()) {
            if (!config.bodies().containsKey(g.name())) throw new IllegalArgumentException("no body for " + g.name());
            if (g.parent() != null && !config.joints().containsKey(g.name())) throw new IllegalArgumentException("no joint for " + g.name());
        }
        if (skeleton.segments().isEmpty() || skeleton.segments().get(0).parent() != null) throw new IllegalArgumentException("the pelvis must come first");
        List<GeoBone> frames = new ArrayList<>();
        for (Skeleton.Segment s : skeleton.segments()) frames.add(need(rig, s.name()));
        GeoBone carrier = frames.get(0);
        while (!coversAll(carrier, frames) && carrier.getParent() != null) carrier = carrier.getParent();
        this.carrier = carrier.getName();
        for (GeoBone b = carrier.getParent(); b != null; b = b.getParent()) overCarrier.add(0, b.getName());
        for (int i = 0; i < skeleton.segments().size(); i++) {
            Skeleton.Segment s = skeleton.segments().get(i);
            GeoBone frame = frames.get(i);
            GeoBone stop = i == 0 ? carrier : need(rig, s.parent());
            GeoBone anchor = i == 0 ? carrier : frame;
            if (i > 0) {
                for (GeoBone b = frame; b != null && b != stop && b != carrier; b = b.getParent()) {
                    if (len(sub(RigFrames.pivot(b), s.anchor())) < 1e-3) {
                        anchor = b;
                        break;
                    }
                }
            }
            anchorBone.put(s.name(), anchor.getName());
            List<String> rest = new ArrayList<>();
            double[] below = {0, 0, 0, 1};
            for (GeoBone b = frame; b != anchor; b = b.getParent()) {
                rest.add(0, b.getName());
                float[] r = rig.rest(b.getName());
                below = qmul(RigFrames.euler(r[0], r[1], r[2]), below);
            }
            // From the parent body's bone (or the carrier) to the anchor's bone, exclusive: at rest too.
            if (i > 0) for (GeoBone b = anchor.getParent(); b != null && b != stop && b != carrier; b = b.getParent()) rest.add(0, b.getName());
            atRest.put(s.name(), rest);
            restBelowAnchor.put(s.name(), below);
        }
        RagdollConfig.Tail t = config.tail();
        boolean hasTail = t != null && !skeleton.chain().isEmpty() && rig.bone(t.anchor()) != null;
        List<String> tail = new ArrayList<>();
        if (hasTail) for (Skeleton.TailBone b : skeleton.chain()) {
            if (rig.bone(b.name()) == null) hasTail = false;
            tail.add(b.name());
        }
        this.tail = hasTail ? List.copyOf(tail) : List.of();
        this.tailAnchor = hasTail ? t.anchor() : null;
    }

    private static GeoBone need(Rig rig, @Nullable String name) {
        GeoBone b = name == null ? null : rig.bone(name);
        if (b == null) throw new IllegalArgumentException("the model has no bone " + name);
        return b;
    }

    private static boolean coversAll(GeoBone over, List<GeoBone> bones) {
        for (GeoBone b : bones) {
            GeoBone up = b;
            while (up != null && up != over) up = up.getParent();
            if (up == null) return false;
        }
        return true;
    }

    public boolean hasTail() {
        return !tail.isEmpty();
    }

    /**
     * The ragdoll of {@code rig}: on {@code file} (the lead's skeleton) if it fits the model (each anchor on its bone's
     * pivot, each tail bone's pivot where it is), else worked out from the bones ({@link #derive}).
     */
    public static RagdollSetup of(Rig rig, RagdollConfig config, @Nullable Skeleton file) {
        if (file != null && fits(rig, config, file)) return new RagdollSetup(config, file, false, rig);
        return new RagdollSetup(config, derive(rig, config), true, rig);
    }

    /** Whether a skeleton file belongs to this model: its bodies and joints are the settings', on the model's pivots. */
    static boolean fits(Rig rig, RagdollConfig config, Skeleton s) {
        if (s.segments().size() != BODIES.size()) return false;
        try {
            RagdollSetup setup = new RagdollSetup(config, s, false, rig);
            for (Skeleton.Segment g : s.segments()) {
                if (!config.bodies().containsKey(g.name()) || g.parent() != null && (!config.joints().containsKey(g.name())
                        || !g.parent().equals(config.joints().get(g.name()).parent()))) return false;
                GeoBone anchor = rig.bone(setup.anchorBone.get(g.name()));
                // The pelvis turns about the carrier, which need not be on its pivot; the others must turn on theirs.
                if (g.parent() != null && len(sub(RigFrames.pivot(anchor), g.anchor())) > 1e-3) return false;
            }
            for (Skeleton.TailBone b : s.chain()) {
                GeoBone bone = rig.bone(b.name());
                if (bone == null || len(sub(RigFrames.pivot(bone), b.c())) > 1e-3) return false;
            }
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * A skeleton worked out from the bones, for a model with no skeleton file of its own (the spec's first rule: a capsule
     * runs along its bone, from its pivot to the next): the chest from {@code UpBody}'s pivot to the neck ({@code AllHead}),
     * each limb from its pivot to the next one's, the pelvis across the hips; head, hands and feet around their own cubes.
     * Her tail, if her settings name one: each bone from its pivot to the next one's, the last to the far end of its cubes,
     * with its cubes' corners.
     */
    public static Skeleton derive(Rig rig, RagdollConfig config) {
        List<Skeleton.Segment> segments = new ArrayList<>();
        for (String name : BODIES) {
            GeoBone bone = need(rig, name);
            RagdollConfig.Joint joint = config.joints().get(name);
            String parent = name.equals("DownBody") ? null : joint == null ? null : joint.parent();
            double radius = config.bodies().containsKey(name) ? config.bodies().get(name).radius() : 2;
            double[] anchor = RigFrames.pivot(bone);
            if (name.equals("UpperBody") && rig.bone("UpBody") != null) anchor = RigFrames.pivot(rig.bone("UpBody"));
            if (name.equals("Head") && rig.bone("AllHead") != null) anchor = RigFrames.pivot(rig.bone("AllHead"));
            String next = switch (name) {
                case "UpperBody" -> rig.bone("AllHead") != null ? "AllHead" : "Head";
                case "RightArm" -> "RightForeArm";
                case "LeftArm" -> "LeftForeArm";
                case "RightForeArm" -> "RightHand";
                case "LeftForeArm" -> "LeftHand";
                case "RightLeg" -> "RightLowerLeg";
                case "LeftLeg" -> "LeftLowerLeg";
                case "RightLowerLeg" -> "RightFoot";
                case "LeftLowerLeg" -> "LeftFoot";
                default -> null;
            };
            double[] c, h;
            if (name.equals("DownBody") && rig.bone("RightLeg") != null && rig.bone("LeftLeg") != null) {
                double[] r = RigFrames.pivot(rig.bone("RightLeg")), l = RigFrames.pivot(rig.bone("LeftLeg"));
                c = mul(sum(r, l), .5);
                h = mul(sub(r, l), .5);
            } else if (next != null && rig.bone(next) != null) {
                double[] end = RigFrames.pivot(rig.bone(next));
                c = mul(sum(anchor, end), .5);
                h = mul(sub(anchor, end), .5);
            } else {
                double[][] box = bounds(bone);
                c = mul(sum(box[0], box[1]), .5);
                double[] size = sub(box[1], box[0]);
                int longest = size[0] >= size[1] && size[0] >= size[2] ? 0 : size[1] >= size[2] ? 1 : 2;
                h = new double[3];
                h[longest] = Math.max(.5, size[longest] * .5 - radius);
            }
            segments.add(new Skeleton.Segment(name, parent, anchor, c, h, null, null));
        }
        List<Skeleton.TailBone> chain = new ArrayList<>();
        RagdollConfig.Tail tail = config.tail();
        if (tail != null) {
            for (int i = 0; i < tail.bones().size(); i++) {
                GeoBone bone = rig.bone(tail.bones().get(i));
                if (bone == null) {
                    chain.clear();
                    break;
                }
                double[] pivot = RigFrames.pivot(bone);
                double[][] verts = corners(bone);
                double[] axis;
                GeoBone next = i + 1 < tail.bones().size() ? rig.bone(tail.bones().get(i + 1)) : null;
                if (next != null) {
                    axis = sub(RigFrames.pivot(next), pivot);
                } else {
                    double[] middle = {0, 0, 0};
                    for (double[] v : verts) middle = add(middle, v, 1.0 / verts.length);
                    axis = mul(middle, 2);
                }
                chain.add(new Skeleton.TailBone(bone.getName(), pivot, axis, verts));
            }
        }
        return new Skeleton(List.copyOf(segments), List.copyOf(chain));
    }

    /** The least and greatest corner of a bone's own cubes, at rest, in the model's frame. */
    private static double[][] bounds(GeoBone bone) {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        double[] pivot = RigFrames.pivot(bone);
        for (double[] v : corners(bone)) {
            double[] p = sum(v, pivot);
            for (int k = 0; k < 3; k++) {
                lo[k] = Math.min(lo[k], p[k]);
                hi[k] = Math.max(hi[k], p[k]);
            }
        }
        if (lo[0] > hi[0]) return new double[][] {pivot, pivot};
        return new double[][] {lo, hi};
    }

    /**
     * A bone's cubes' corners from its pivot, at rest, eight a cube as the lead's skeleton files have them: from the cube's
     * least corner, x, then y, then z, each way or not; the cube's own turn about its pivot.
     */
    static double[][] corners(GeoBone bone) {
        List<double[]> out = new ArrayList<>();
        double[] pivot = RigFrames.pivot(bone);
        for (GeoCube cube : bone.getCubes()) {
            double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices()) {
                    double[] p = {v.position().x() * 16, v.position().y() * 16, v.position().z() * 16};
                    for (int k = 0; k < 3; k++) {
                        lo[k] = Math.min(lo[k], p[k]);
                        hi[k] = Math.max(hi[k], p[k]);
                    }
                }
            }
            if (lo[0] > hi[0]) continue;
            double[] turn = RigFrames.euler(cube.rotation().x(), cube.rotation().y(), cube.rotation().z());
            double[] cubePivot = {cube.pivot().x(), cube.pivot().y(), cube.pivot().z()};
            for (int k = 0; k < 8; k++) {
                double[] corner = {(k & 1) != 0 ? hi[0] : lo[0], (k & 2) != 0 ? hi[1] : lo[1], (k & 4) != 0 ? hi[2] : lo[2]};
                out.add(sub(sum(rot(turn, sub(corner, cubePivot)), cubePivot), pivot));
            }
        }
        return out.toArray(new double[0][]);
    }

    /** A capsule's far end from its joint (for drawing a joint's limits). */
    static double reach(Skeleton.Segment s) {
        double[] h = s.h(), a = sub(sum(s.c(), h), s.anchor()), b = sub(sub(s.c(), h), s.anchor());
        return Math.max(len(a), len(b));
    }

    /** Which way a body points from its joint, at rest (unit). */
    static double[] along(Skeleton.Segment s) {
        double[] h = s.h(), a = sub(sum(s.c(), h), s.anchor()), b = sub(sub(s.c(), h), s.anchor());
        return unit(len(a) >= len(b) ? a : b);
    }
}
