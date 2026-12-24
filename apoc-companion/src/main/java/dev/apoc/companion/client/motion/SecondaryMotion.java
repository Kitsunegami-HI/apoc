package dev.apoc.companion.client.motion;

import dev.apoc.companion.client.motion.MotionProfile.Contact;
import dev.apoc.companion.client.motion.MotionProfile.Joint;
import dev.apoc.companion.client.motion.MotionProfile.Kind;
import dev.apoc.companion.client.ragdoll.RigFrames;
import dev.apoc.companion.client.wet.Wetness;
import dev.apoc.companion.geo.cache.object.GeoBone;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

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
        Driver driver;
        boolean visible, corrected;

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
        remainder = 0;
    }

    private void bind(MotionProfile next) {
        reset();
        profile = next;
        Map<GeoBone, Frame> bound = new IdentityHashMap<>();
        for (Joint j : next.joints) {
            Frame f = frame(j.bone(), bound);
            f.driver = new Driver(j, f);
            for (Contact c : j.contacts()) f.driver.contacts.add(new Collider(c, frame(c.body(), bound)));
        }
    }

    /** Call once the rig has been posed from scratch. Repeated draws at the same game time just replay the offset. */
    public void apply(MotionProfile next, double seconds, double x, double y, double z, float bodyYaw,
                      double weight, boolean water, boolean helmet, boolean chestGear) {
        apply(next, seconds, x, y, z, bodyYaw, weight, water, helmet, chestGear, null);
    }

    public void apply(MotionProfile next, double seconds, double x, double y, double z, float bodyYaw,
                      double weight, boolean water, boolean helmet, boolean chestGear, @javax.annotation.Nullable Wetness wet) {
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
        // Frame insertion is parent-first. Children follow the solved parent, even across undriven pivots.
        // The first pass above makes colliders available regardless of the order of the arms and legs in the file.
        for (Frame f : frames) {
            f.corrected = f.parent != null && f.parent.corrected;
            if (f.corrected) f.sample(feet, yaw);
            Driver s = f.driver;
            if (s == null) continue;
            boolean held = switch (s.joint.kind()) {
                case HAIR, EAR -> helmet;
                case CHEST -> chestGear;
                default -> false;
            };
            if (held || !s.frame.visible) {
                s.primary.ready = false;
                if (s.other != null) s.other.ready = false;
                continue;
            }
            double load = 0;
            if (wet != null) {
                int band = Wetness.band(f.bone.getPivotY() + (float) s.joint.y() / 2);
                load = switch (s.joint.kind()) {
                    case TAIL, HAIR, EAR -> wet.at(Wetness.Material.FUR, band);
                    case CLOTH -> wet.at(Wetness.Material.FABRIC, band);
                    default -> 0;
                };
            }
            s.primary.advance(restart, elapsed, steps, remainder, water, load);
            if (s.other != null) s.other.advance(restart, elapsed, steps, remainder, water, load);
            s.write(remainder / STEP, weight);
            f.corrected = true;
            f.sample(feet, yaw);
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
        boolean ready;

        Spring(Joint joint, Frame frame, double lateral) {
            this.joint = joint;
            this.frame = frame;
            lever = new Vector3d(joint.x() + lateral, joint.y(), joint.z());
            radius = lever.length() * joint.limit();
            omega = 2 * Math.PI * joint.hz();
        }

        void advance(boolean restart, double elapsed, int steps, double rest, boolean water, double load) {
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
            double damping = 2 * omega * (joint.damping() + load * .28 + (water ? 0.45 : 0));
            double inertia = joint.inertia() * (1 - load * .34) * (water ? 0.52 : 1);
            double k = omega * omega;
            double trail = joint.trail() * lever.length() * (1 - .58 * load) * (water ? .45 : 1);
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
                // A speed-dependent equilibrium keeps loose ends streaming at steady speed.
                // Saturate at five blocks per second so fast turns cannot grow the force without bound.
                if (trail > 0) velocity.fma(-STEP * k * trail / Math.max(5 * UNITS, speed.length()), speed);
                velocity.y -= STEP * k * (joint.sag() + load * radius * .33) * (water ? 0.35 : 1);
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

        Vector3d displacement(double fraction) {
            before.lerp(offset, fraction, tmp);
            return frame.turn.transformInverse(tmp);
        }
    }

    /** One-way contact. Project the cloth sample out of the moving capsule by turning about its pin. */
    private static final class Collider {
        final Contact contact;
        final Frame body;
        final Vector3d start = new Vector3d(), axis = new Vector3d(), point = new Vector3d(), normal = new Vector3d();
        final Quaterniond rotation = new Quaterniond();

        Collider(Contact contact, Frame body) {
            this.contact = contact;
            this.body = body;
        }

        void project(Frame cloth, Vector3d turn) {
            if (!body.visible) return;
            // Work in the uncorrected cloth frame. All lengths are in model units.
            body.turn.transform(start.set(contact.from())).add(body.pivot).sub(cloth.pivot);
            body.turn.transform(axis.set(contact.to()).sub(contact.from()));
            cloth.turn.transformInverse(start);
            cloth.turn.transformInverse(axis);
            double angle = turn.length();
            point.set(contact.probe());
            if (angle > 1e-8) rotation.rotationAxis(angle, turn.x / angle, turn.y / angle, turn.z / angle).transform(point);
            normal.set(point).sub(start);
            double t = normal.dot(axis) / Math.max(1e-9, axis.lengthSquared());
            normal.fma(-Math.clamp(t, 0, 1), axis);
            double distance = normal.length();
            if (distance >= contact.radius()) return;
            if (distance < 1e-7) {
                // On the centre line, use the rest side; a fully radial constraint has no angular solution.
                normal.set(contact.probe()).sub(point);
                if (normal.lengthSquared() < 1e-10) return;
            }
            normal.normalize();
            point.cross(normal, axis);
            double gradient = axis.lengthSquared();
            if (gradient < 1e-8) return;
            turn.fma(Math.min((contact.radius() - distance) / gradient, .24 / Math.sqrt(gradient)), axis);
        }
    }

    private static final class Driver {
        final Joint joint;
        final Frame frame;
        final Spring primary, other;
        final List<Collider> contacts = new ArrayList<>();
        final Vector3d turn = new Vector3d();
        final Quaterniond local = new Quaterniond();

        Driver(Joint joint, Frame frame) {
            this.joint = joint;
            this.frame = frame;
            primary = new Spring(joint, frame, joint.halfSpan());
            other = joint.halfSpan() == 0 ? null : new Spring(joint, frame, -joint.halfSpan());
        }

        void write(double fraction, double weight) {
            if (joint.limit() == 0) return;
            Vector3d delta = primary.displacement(fraction);
            if (other != null) {
                // Two independently integrated points. Fit a continuous front to their mean pitch and
                // differential lift and depth, leaving the collar, back, waist and all load-bearing bones stationary.
                Vector3dc second = other.displacement(fraction);
                double pitch = (joint.y() * (delta.z + second.z()) - joint.z() * (delta.y + second.y()))
                        / (2 * Math.max(.25, joint.y() * joint.y() + joint.z() * joint.z()));
                double roll = (delta.y - second.y()) / (2 * joint.halfSpan());
                double twist = (second.z() - delta.z) / (2 * joint.halfSpan());
                turn.set(pitch, Math.clamp(twist, -joint.limit() * .22, joint.limit() * .22),
                        Math.clamp(roll, -joint.limit() * .42, joint.limit() * .42));
            } else {
                primary.lever.cross(delta, turn).div(primary.lever.lengthSquared());
                if (joint.kind() == Kind.CHEST) turn.set(turn.x, 0, 0);
            }
            for (int i = 0; i < 3 && !contacts.isEmpty(); i++) {
                for (Collider c : contacts) {
                    c.project(frame, turn);
                    if (turn.lengthSquared() > joint.limit() * joint.limit()) turn.normalize(joint.limit());
                }
            }
            double angle = turn.length();
            if (angle < 1e-6 || !Double.isFinite(angle)) return;
            GeoBone bone = frame.bone;
            local.rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX())
                    .rotateAxis(weight * Math.min(angle, joint.limit()), turn.x / angle, turn.y / angle, turn.z / angle);
            RigFrames.turn(bone, new double[]{local.x, local.y, local.z, local.w});
        }
    }
}
