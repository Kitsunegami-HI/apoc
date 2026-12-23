package dev.apoc.companion.client.motion;

import dev.apoc.companion.client.motion.MotionProfile.Joint;
import dev.apoc.companion.client.motion.MotionProfile.Kind;
import dev.apoc.companion.client.ragdoll.RigFrames;
import dev.apoc.companion.geo.cache.object.GeoBone;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * History of one entity, never of the shared Rig. Sample the animated pose first, then add bounded local turns.
 * A tip follows its moving target with a damped spring in world space. The target includes the animation:
 * a wag, a blink or a deliberate ear movement never becomes the next frame's rest pose.
 */
public final class SecondaryMotion {
    private static final double STEP = 1.0 / 120;
    private static final double MAX_GAP = 0.25;
    private static final double UNITS = 32;
    private final List<Frame> frames = new ArrayList<>();
    private final List<Spring> springs = new ArrayList<>();
    private final Vector3d feet = new Vector3d();
    private final Quaterniond yaw = new Quaterniond();
    private MotionProfile profile = MotionProfile.OFF;
    private double last, remainder;

    /** Only the ancestors of the configured bones. Same pivot and offset conventions as RigFrames. */
    private static final class Frame {
        final GeoBone bone;
        final Frame parent;
        final Quaterniond turn = new Quaterniond();
        final Vector3d pivot = new Vector3d();
        boolean visible;

        Frame(GeoBone bone, Frame parent) {
            this.bone = bone;
            this.parent = parent;
        }

        void sample(Vector3d origin, Quaterniond yaw) {
            pivot.set(bone.getPivotX() - bone.getPosX(), bone.getPivotY() + bone.getPosY(), bone.getPivotZ() + bone.getPosZ());
            visible = !bone.isHidden() && Math.abs(bone.getScaleX() * bone.getScaleY() * bone.getScaleZ()) > 1e-5;
            if (parent == null) {
                yaw.transform(pivot).add(origin);
                turn.set(yaw);
            } else {
                visible &= parent.visible;
                GeoBone p = parent.bone;
                pivot.sub(p.getPivotX(), p.getPivotY(), p.getPivotZ());
                parent.turn.transform(pivot).add(parent.pivot);
                turn.set(parent.turn);
            }
            turn.rotateZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX());
        }
    }

    private Frame frame(GeoBone bone, Map<GeoBone, Frame> bound) {
        Frame f = bound.get(bone);
        if (f == null) {
            Frame parent = bone.getParent() == null ? null : frame(bone.getParent(), bound);
            f = new Frame(bone, parent);
            bound.put(bone, f);
            frames.add(f);
        }
        return f;
    }

    public void reset() {
        if (profile == MotionProfile.OFF) return;
        profile = MotionProfile.OFF;
        frames.clear();
        springs.clear();
        remainder = 0;
    }

    private void bind(MotionProfile next) {
        reset();
        profile = next;
        Map<GeoBone, Frame> bound = new IdentityHashMap<>();
        for (Joint j : next.joints) springs.add(new Spring(j, frame(j.bone(), bound)));
    }

    /** Call once the rig has been posed from scratch. Repeated draws at the same game time just replay the offset. */
    public void apply(MotionProfile next, double seconds, double x, double y, double z, float bodyYaw,
                      double weight, boolean water, boolean helmet, boolean chestGear) {
        if (weight <= 0 || next == MotionProfile.OFF) {
            reset();
            return;
        }
        double elapsed = seconds - last;
        if (profile != next) {
            bind(next);
            elapsed = -1;
        }
        boolean restart = elapsed < 0 || elapsed > MAX_GAP || feet.distanceSquared(x * UNITS, y * UNITS, z * UNITS) > 16 * UNITS * UNITS;
        if (restart) remainder = elapsed = 0;
        last = seconds;
        feet.set(x, y, z).mul(UNITS);
        yaw.rotationY(Math.toRadians(180 - bodyYaw));
        for (Frame f : frames) f.sample(feet, yaw);

        double span = remainder + elapsed;
        int steps = (int) Math.floor(span / STEP + 1e-9);
        remainder = Math.max(0, span - steps * STEP);
        for (Spring s : springs) {
            boolean held = switch (s.joint.kind()) {
                case HAIR, EAR -> helmet;
                case CHEST -> chestGear;
                default -> false;
            };
            if (held || !s.frame.visible) {
                s.ready = false;
                continue;
            }
            s.advance(restart, elapsed, steps, remainder, water);
            s.write(remainder / STEP, weight);
        }
    }

    private static final class Spring {
        final Joint joint;
        final Frame frame;
        final Vector3d lever;
        final double radius, omega;
        final Vector3d target = new Vector3d(), lastTarget = new Vector3d(), anchor = new Vector3d();
        final Vector3d speed = new Vector3d(), before = new Vector3d(), offset = new Vector3d(), velocity = new Vector3d();
        final Vector3d tmp = new Vector3d();
        final Quaterniond local = new Quaterniond();
        boolean ready;

        Spring(Joint joint, Frame frame) {
            this.joint = joint;
            this.frame = frame;
            lever = new Vector3d(joint.x(), joint.y(), joint.z());
            radius = lever.length() * joint.limit();
            omega = 2 * Math.PI * joint.hz();
        }

        void advance(boolean restart, double elapsed, int steps, double rest, boolean water) {
            frame.turn.transform(lever, target).add(frame.pivot);
            if (restart || !ready) {
                lastTarget.set(target);
                anchor.set(target);
                speed.zero();
                before.zero();
                offset.zero();
                velocity.zero();
                ready = true;
                return;
            }
            if (elapsed == 0) return;
            double damping = 2 * omega * (joint.damping() + (water ? 0.45 : 0));
            double inertia = joint.inertia() * (water ? 0.52 : 1);
            double k = omega * omega;
            double drag = 1 / (1 + STEP * damping + STEP * STEP * k);
            for (int i = steps - 1; i >= 0; i--) {
                // Resample the segment at fixed instants even if the render rate changes between draws.
                lastTarget.lerp(target, 1 - (rest + i * STEP) / elapsed, tmp);
                velocity.fma(inertia, speed);
                tmp.sub(anchor, speed).mul(1 / STEP);
                anchor.set(tmp);
                velocity.fma(-inertia, speed);
                before.set(offset);
                velocity.fma(-STEP * k, offset);
                velocity.y -= STEP * k * joint.sag() * (water ? 0.35 : 1);
                velocity.mul(drag);
                offset.fma(STEP, velocity);
                if (radius > 0 && offset.lengthSquared() > radius * radius) {
                    offset.normalize(radius);
                    double outward = velocity.dot(offset) / (radius * radius);
                    if (outward > 0) velocity.fma(-outward, offset);
                }
            }
            lastTarget.set(target);
        }

        void write(double fraction, double weight) {
            if (radius == 0) return;
            before.lerp(offset, fraction, tmp);
            // Rotation perpendicular to the lever preserves segment length. The chest panel is a single hinge.
            frame.turn.transformInverse(tmp);
            lever.cross(tmp, tmp).mul(weight / lever.lengthSquared());
            if (joint.kind() == Kind.CHEST) tmp.set(tmp.x, 0, 0);
            double angle = tmp.length();
            if (angle < 1e-6 || !Double.isFinite(angle)) return;
            GeoBone bone = frame.bone;
            local.rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX())
                    .rotateAxis(Math.min(angle, joint.limit()), tmp.x / angle, tmp.y / angle, tmp.z / angle);
            // Use the same ZYX decomposition as RigPoser, including for non-zero rest rotations.
            RigFrames.turn(bone, new double[]{local.x, local.y, local.z, local.w});
        }
    }
}
