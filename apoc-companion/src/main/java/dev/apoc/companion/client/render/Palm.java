package dev.apoc.companion.client.render;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** All lengths in blocks, in the player's body frame (+x left, +y up, +z forward). */
final class Palm {
    record Surface(AABB box, boolean target) {}
    record Pose(float pitch, float yaw, float stretch, Vec3 aim) {}
    static final double UNIT = .9375 / 16;
    static final double LENGTH = 10 * UNIT;
    static final double MAX = LENGTH * 1.26;

    static Vec3 shoulder(int side, boolean slim) {
        return new Vec3(side * (slim ? 5.5 : 6) * UNIT, 1.501 * .9375 - (slim ? 2.5 : 2) * UNIT, 0);
    }

    private static double clamp(double n, double min, double max) { return Math.max(min, Math.min(max, n)); }

    // Pick the nearer hand once per stroke. A wag across the midline must not swap hands mid-animation.
    static int tailHand(List<Surface> faces, int preferred) {
        double sum = 0, weight = 0;
        for (Surface s : faces) {
            if (!s.target) continue;
            Vec3 p = s.box.getCenter();
            if (p.z < .06 || p.y < .32) continue;
            double w = 1 / (.06 + Math.pow(p.y - .90, 2) + Math.pow(p.z - .43, 2));
            weight += w;
            sum += p.x * w;
        }
        return sum * preferred < -.048 * weight ? -preferred : preferred;
    }

    // Choose a reachable patch, not the last joint. A large fluffy tip can be behind the torso.
    static Vec3 patch(List<Surface> surfaces, Vec3 shoulder, boolean ear, double phase, Vec3 last) {
        double best = Double.MAX_VALUE;
        Vec3 chosen = null;
        double top = -10;
        for (Surface s : surfaces) if (s.target) top = Math.max(top, s.box.maxY);
        for (Surface s : surfaces) {
            if (!s.target) continue;
            Vec3 p = s.box.getCenter();
            if (p.z < .07 || p.y < .24 || p.distanceToSqr(shoulder) > 1.55) continue;
            double y = ear ? top - .085 + .043 * Math.sin(phase) : Math.min(top - .05, 1.02) + .074 * Math.sin(phase);
            double dx = p.x - (ear ? .57 : .72) * shoulder.x;
            double score = dx * dx + (p.y - y) * (p.y - y) * 2 + .25 * Math.pow(p.z - (ear ? .66 : .41), 2)
                    + (last == null ? 0 : last.distanceToSqr(p) * .18);
            if (score >= best) continue;
            best = score;
            chosen = new Vec3(p.x, clamp(y, s.box.minY, s.box.maxY), p.z);
        }
        return chosen;
    }

    /** Approach a hanging tip from below. Prefer a reachable outside face, never the root above the bangs. */
    static Vec3 cradle(List<Surface> surfaces, Vec3 origin, int side, boolean lop, Vec3 last) {
        double cost = Double.POSITIVE_INFINITY;
        Vec3 best = null;
        for (var surface : surfaces) {
            if (!surface.target) continue;
            var point = surface.box.getCenter();
            if (point.z < .06 || point.y < .25 || lop && point.x * side < 0) continue;
            var palm = new Vec3(point.x + side * (lop ? .123 : .048), surface.box.minY - (lop ? .14 : .135), point.z + .085);
            double reach = origin.distanceTo(palm);
            if (reach > 1.12) continue;
            double score = Math.pow(palm.y - (lop ? 1.12 : .89), 2)
                    + Math.pow(palm.x - side * .39, 2) + .35 * Math.pow(palm.z - .49, 2)
                    + Math.max(0, reach - MAX) + (last == null ? 0 : last.distanceToSqr(palm) * .42);
            if (score < cost) { best = palm; cost = score; }
        }
        return best;
    }

    /** Sweep the centre and perimeter, including the sleeve, against the latest unfiltered geometry. */
    private record Hit(double length, boolean fur) {}

    private static Hit sweep(List<Surface> surfaces, Vec3 origin, Vec3 axis, double radius) {
        Vec3 across = new Vec3(axis.z, 0, -axis.x).normalize();
        if (across.lengthSqr() < .1) across = new Vec3(1, 0, 0);
        Vec3 up = axis.cross(across);
        double length = MAX;
        boolean fur = false;
        double ix = reciprocal(axis.x), iy = reciprocal(axis.y), iz = reciprocal(axis.z);
        for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) {
            Vec3 start = origin.add(across.scale(u * radius)).add(up.scale(v * radius));
            for (int i = 0; i < surfaces.size(); i++) {
                Surface s = surfaces.get(i);
                AABB b = s.box;
                double x1 = (b.minX - start.x) * ix, x2 = (b.maxX - start.x) * ix;
                double near = Math.max(0, Math.min(x1, x2)), far = Math.min(length, Math.max(x1, x2));
                if (near > far) continue;
                double y1 = (b.minY - start.y) * iy, y2 = (b.maxY - start.y) * iy;
                near = Math.max(near, Math.min(y1, y2));
                far = Math.min(far, Math.max(y1, y2));
                if (near > far) continue;
                double z1 = (b.minZ - start.z) * iz, z2 = (b.maxZ - start.z) * iz;
                near = Math.max(near, Math.min(z1, z2));
                if (near > Math.min(far, Math.max(z1, z2))) continue;
                length = near;
                fur = s.target;
            }
        }
        return new Hit(Math.max(0, length - .012), fur);
    }

    private static double reciprocal(double n) { return Math.abs(n) < 1e-8 ? 1e8 : 1 / n; }

    static Vec3 direction(double pitch, double yaw) {
        return new Vec3(Math.sin(pitch) * Math.sin(yaw), -Math.cos(pitch), -Math.sin(pitch) * Math.cos(yaw));
    }

    static Pose solve(List<Surface> faces, int side, boolean slim, boolean ear, double phase,
                      double weight, Vec3 last, double elapsed) {
        Vec3 origin = shoulder(side, slim);
        Vec3 goal = patch(faces, origin, ear, phase, last);
        return reach(faces, origin, side, slim, ear, goal, weight, last, elapsed);
    }

    static Pose reach(List<Surface> faces, Vec3 origin, int side, boolean slim, boolean ear, Vec3 goal,
                      double weight, Vec3 last, double elapsed) {
        if (goal == null || !Double.isFinite(goal.lengthSqr())) return null;
        double blend = 1 - Math.exp(-Math.max(0, elapsed) * .86);
        Vec3 aim = last == null ? goal : last.lerp(goal, blend);
        Vec3 delta = aim.subtract(origin);
        double pitch = Math.atan2(-delta.horizontalDistance(), -delta.y);
        double yaw = clamp(Math.atan2(-delta.x, delta.z), -.92, .92);
        // Approach the ear from above the fringe and the tail from below the jacket.
        double radius = slim ? .106 : .125;
        double best = Double.POSITIVE_INFINITY, lift = 0, swing = 0;
        for (int i = 0; i <= 3; i++) {
            for (int j = -1; j <= 1; j++) {
                double dp = (ear ? -.115 : .092) * i, dy = j * .14;
                var ray = direction(pitch + dp, yaw + dy);
                Hit hit = sweep(faces, origin, ray, radius);
                double error = aim.distanceToSqr(origin.add(ray.scale(hit.length)));
                double cost = error + .085 * (dp * dp + dy * dy) + (hit.fur ? 0 : .048);
                if (cost < best) { best = cost; lift = dp; swing = dy; }
            }
        }
        double w = clamp(weight, 0, 1);
        w = w * w * (3 - 2 * w);
        pitch = -.11 + w * (pitch + lift + .11);
        yaw = w * (yaw + swing);
        Hit hit = sweep(faces, origin, direction(pitch, yaw), radius);
        double desired = LENGTH + w * (Math.min(MAX, delta.length() + .03) - LENGTH);
        double distance = Math.min(desired, hit.length);
        if (distance < .29) {
            pitch = -.24;
            yaw = side * .55;
            distance = Math.min(LENGTH, sweep(faces, origin, direction(pitch, yaw), radius).length);
        }
        return new Pose((float) pitch, (float) yaw, (float) clamp(distance / LENGTH, .5, 1.26), aim);
    }
}
