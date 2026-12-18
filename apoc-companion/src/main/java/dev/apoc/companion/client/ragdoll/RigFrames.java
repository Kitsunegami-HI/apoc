package dev.apoc.companion.client.ragdoll;

import static dev.apoc.companion.ragdoll.Maths.exp;
import static dev.apoc.companion.ragdoll.Maths.inv;
import static dev.apoc.companion.ragdoll.Maths.qmul;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static dev.apoc.companion.ragdoll.Maths.sum;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.cache.object.GeoBone;
import java.util.HashMap;
import java.util.Map;

/**
 * Her bones' places in her model's frame, as GeckoLib draws them: a bone's offset (its x the other way), then its turn
 * (z, then y, then x) about its pivot, on its parent's. Model units (her models are drawn at half size: 32 a block), y up,
 * her front −z: the frame the lead's skeleton files and the solver use. Quaternions are {x, y, z, w}.
 */
public final class RigFrames {
    /** Where a bone puts a point: {@code rot(q, x) + t}. */
    public record Frame(double[] q, double[] t) {
        public double[] apply(double[] x) {
            return sum(rot(q, x), t);
        }

        static final Frame IDENTITY = new Frame(new double[] {0, 0, 0, 1}, new double[] {0, 0, 0});
    }

    private final Rig rig;
    private final Map<GeoBone, Frame> frames = new HashMap<>();

    public RigFrames(Rig rig) {
        this.rig = rig;
    }

    /** Forget what was worked out: the bones have changed. */
    public void clear() {
        frames.clear();
    }

    public Frame of(String name) {
        GeoBone bone = rig.bone(name);
        return bone == null ? Frame.IDENTITY : of(bone);
    }

    public Frame of(GeoBone bone) {
        Frame f = frames.get(bone);
        if (f != null) return f;
        Frame parent = bone.getParent() == null ? Frame.IDENTITY : of(bone.getParent());
        double[] l = local(bone), pivot = pivot(bone);
        double[] offset = {-bone.getPosX(), bone.getPosY(), bone.getPosZ()};
        f = new Frame(qmul(parent.q(), l), sum(parent.t(), rot(parent.q(), sub(sum(offset, pivot), rot(l, pivot)))));
        frames.put(bone, f);
        return f;
    }

    public static double[] pivot(GeoBone bone) {
        return new double[] {bone.getPivotX(), bone.getPivotY(), bone.getPivotZ()};
    }

    /** A bone's own turn, from its angles. */
    public static double[] local(GeoBone bone) {
        return euler(bone.getRotX(), bone.getRotY(), bone.getRotZ());
    }

    /** GeckoLib's angles (radians, z then y then x) as a quaternion. */
    public static double[] euler(double x, double y, double z) {
        return qmul(qmul(exp(new double[] {0, 0, z}), exp(new double[] {0, y, 0})), exp(new double[] {x, 0, 0}));
    }

    /** A quaternion as GeckoLib's angles {x, y, z} (radians; z then y then x). */
    public static float[] angles(double[] q) {
        double x = q[0], y = q[1], z = q[2], w = q[3];
        double r00 = 1 - 2 * (y * y + z * z), r01 = 2 * (x * y - z * w), r10 = 2 * (x * y + z * w), r11 = 1 - 2 * (x * x + z * z);
        double r20 = 2 * (x * z - y * w), r21 = 2 * (y * z + x * w), r22 = 1 - 2 * (x * x + y * y);
        double beta = Math.asin(Math.max(-1, Math.min(1, -r20)));
        double alpha, gamma;
        if (Math.abs(r20) < 0.999999) {
            alpha = Math.atan2(r21, r22);
            gamma = Math.atan2(r10, r00);
        } else {
            alpha = 0;
            gamma = Math.atan2(-r01, r11);
        }
        return new float[] {(float) alpha, (float) beta, (float) gamma};
    }

    /** Sets a bone's own turn to {@code q}. */
    public static void turn(GeoBone bone, double[] q) {
        float[] a = angles(q);
        bone.updateRotation(a[0], a[1], a[2]);
    }

    /** Sets a bone's offset to {@code t} in its parent's frame (GeckoLib keeps x the other way). */
    public static void offset(GeoBone bone, double[] t) {
        bone.updatePosition((float) -t[0], (float) t[1], (float) t[2]);
    }

    /** {@code world}, a turn in the model's frame, as the bone's own turn under {@code parent}. */
    public static double[] localOf(Frame parent, double[] world) {
        return qmul(inv(parent.q()), world);
    }
}
