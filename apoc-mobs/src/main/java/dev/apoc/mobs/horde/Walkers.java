package dev.apoc.mobs.horde;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** The same line and clock on both sides. Nothing about an individual has to be remembered as it walks. */
public final class Walkers {
    public static final double PACE = 1.7 / 20;
    /** Four bits per step, from the centre outwards. Zero ends that side. */
    public record Point(double x, double y, double z, long ground, int span) {
        public Point(double x, double y, double z, long ground) {
            this(x, y, z, ground, -1);
        }

        public Point(double x, double y, double z, int width) {
            this(x, y, z, flat(width));
        }

        public static long flat(int width) {
            long side = 0x5555555L & (1L << (4 * width)) - 1;
            return side | side << 28;
        }

        private static int shift(int column) {
            return (column < 0 ? 0 : 28) + 4 * (Math.abs(column) - 1);
        }

        public static long step(long profile, int column, double aboveCentre) {
            int shift = shift(column);
            double previous = rise(profile, column - Integer.signum(column));
            long code = 5 + Math.round(4 * (aboveCentre - previous));
            return (profile & ~(15L << shift)) | code << shift;
        }

        private static double rise(long profile, int column) {
            int quarters = 0;
            for (int i = Math.abs(column); i > 0; i--) {
                int code = (int) (profile >> shift(column < 0 ? -i : i)) & 15;
                if (code != 0) quarters += code - 5;
            }
            return quarters * 0.25;
        }

        public double floor(int column) {
            return y + rise(ground, column);
        }

        public int width(int side) {
            long steps = (ground >>> (side < 0 ? 0 : 28)) & 0xfffffff;
            return (Long.SIZE - Long.numberOfLeadingZeros(steps) + 3) / 4;
        }
    }

    /** Reused by a whole pass, whether to draw them or to see who was hit. */
    public static final class Walker {
        public double x, y, z, along, offset, width, centerX, centerZ;
        public float yaw, phase, rate;
        public int look, segment;
        public boolean walking;
    }

    private final Point[] points;
    private final double[] distance, forwardX, forwardZ, left, right;
    private final int seed, count;
    private int junction = -1;
    private final double[] side, loose, tight;
    private final Positions moving, waiting;
    private final List<Exit> exits = new ArrayList<>();

    private record Exit(double distance, double[] delay) {}

    public Walkers(List<Point> path, int seed) {
        this(path, seed, 300, 0);
    }

    Walkers(List<Point> path, int seed, int count, double base) {
        points = path.toArray(Point[]::new);
        this.seed = seed;
        this.count = count;
        left = new double[points.length];
        right = new double[points.length];
        side = new double[count];
        loose = new double[count];
        tight = new double[count];
        moving = new Positions();
        waiting = new Positions();
        scatter();
        distance = new double[points.length];
        forwardX = new double[points.length];
        forwardZ = new double[points.length];
        distance[0] = base;
        for (int i = 1; i < points.length; i++) {
            Point a = points[i - 1], b = points[i];
            distance[i] = distance[i - 1] + Math.hypot(Math.hypot(b.x - a.x, b.z - a.z), b.y - a.y);
        }
        // A shared tangent at a corner keeps an outside lane from jumping across the pavement.
        for (int i = 0; i < points.length; i++) {
            int span = points[i].span;
            left[i] = span < 0 ? points[i].width(-1) : (span & 255) / 32.0;
            right[i] = span < 0 ? points[i].width(1) : (span >> 8 & 255) / 32.0;
            if (span >= 0) junction = i;
            Point a = points[Math.max(0, i - 1)];
            Point b = points[span >= 0 && i > 0 ? i : Math.min(i + 1, points.length - 1)];
            double len = Math.hypot(b.x - a.x, b.z - a.z);
            if (len == 0) continue;
            forwardX[i] = (b.x - a.x) / len;
            forwardZ[i] = (b.z - a.z) / len;
        }
        // The inside of a tight bend is shorter. Keep the offset paths from folding back across one another.
        for (int i = 1; i < points.length; i++) {
            double turn = forwardX[i - 1] * forwardZ[i] - forwardZ[i - 1] * forwardX[i];
            if (Math.abs(turn) < 0.01 || points[i].span >= 0) continue;
            double[] inside = turn > 0 ? right : left;
            double limit = 0.15 * (distance[i] - distance[i - 1]) / Math.abs(turn);
            if (points[i - 1].span < 0) inside[i - 1] = Math.min(inside[i - 1], limit);
            inside[i] = Math.min(inside[i], limit);
        }
        taper(left);
        taper(right);
        // Leaving a bottleneck should not send the whole queue racing after the leader at once.
        for (int i = 0; i + 1 < points.length; i++) {
            double w = (left[i] + right[i]) * 0.5;
            if (w >= 3 || left[i + 1] + right[i + 1] <= 2 * w || i > 0 && left[i - 1] + right[i - 1] < 2 * w) continue;
            double[] delay = tight.clone();
            for (int k = 1; k < count; k++) {
                delay[k] = Math.max(delay[k], delay[k - 1] + 0.01);
                for (int j = k - 1; j >= 0 && delay[k] - delay[j] < 1.05; j--) {
                    delay[k] = Math.max(delay[k], delay[j] + gap(w * Math.abs(side[k] - side[j])));
                }
            }
            exits.add(new Exit(distance[i], delay));
        }
    }

    private void taper(double[] width) {
        for (int i = 1; i < width.length; i++) {
            width[i] = Math.min(width[i], width[i - 1] + 0.35 * (distance[i] - distance[i - 1]));
        }
        for (int i = width.length - 2; i >= 0; i--) {
            if (points[i].span >= 0) continue;
            width[i] = Math.min(width[i], width[i + 1] + 0.35 * (distance[i + 1] - distance[i]));
        }
    }

    public Point point(int i) {
        return points[i];
    }

    public int size() {
        return points.length;
    }

    /** About {@code blocks} further along the way than where it passes nearest to {@code from}. */
    public Vec3 onward(Vec3 from, double blocks) {
        int near = nearest(from), to = near;
        while (to < points.length - 1 && distance[to] - distance[near] < blocks) to++;
        return new Vec3(points[to].x, points[to].y, points[to].z);
    }

    /** How far along the way it passes nearest to {@code at}. */
    public double along(Vec3 at) {
        return distance[nearest(at)];
    }

    private int nearest(Vec3 from) {
        int near = 0;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < points.length; i++) {
            double d = from.distanceToSqr(points[i].x, points[i].y, points[i].z);
            if (d < best) {
                best = d;
                near = i;
            }
        }
        return near;
    }

    public Point end() {
        return points[points.length - 1];
    }

    public double length() {
        return distance[distance.length - 1];
    }

    double start() {
        return distance[0];
    }

    Walkers join(double tail, double head, List<Point> ahead) {
        return join(tail, head, ahead, 0);
    }

    Walkers join(double tail, double head, List<Point> ahead, int front) {
        // The delay at an exit still governs the tail after it has passed the narrow part.
        for (Exit exit : exits) {
            if (tail <= exit.distance) break;
            if ((tail - exit.distance) * 0.12 < exit.delay[count - 1] - tight[count - 1]) tail = exit.distance;
        }
        int first = segment(tail), last = segment(head);
        if (first == 0 && ahead.isEmpty()) return this;
        List<Point> path = new ArrayList<>();
        for (int i = first; i <= last; i++) path.add(points[i]);
        if (first > 0) {
            Point a = points[first];
            path.set(0, new Point(a.x, a.y, a.z, a.ground, a.span < 0 ? span(first, 0) : a.span));
        }
        if (ahead.isEmpty()) {
            for (int i = last + 1; i < points.length; i++) path.add(points[i]);
        } else {
            Point a = points[last], b = points[last + 1];
            double f = (head - distance[last]) / (distance[last + 1] - distance[last]);
            double x = a.x + f * (b.x - a.x), z = a.z + f * (b.z - a.z);
            if (fixed(x) == fixed(a.x) && fixed(z) == fixed(a.z)) path.removeLast();
            // Never taper back into occupied ground when the new road starts at a pinch.
            path.add(new Point(x, a.y + f * (b.y - a.y), z, (f < 0.5 ? a : b).ground, span(last, f) | front << 16));
            path.addAll(ahead.subList(1, ahead.size()));
        }
        return new Walkers(path, seed, count, distance[first]);
    }

    private int span(int i, double f) {
        int l = (int) Math.round(32 * (left[i] + f * (left[i + 1] - left[i])));
        int r = (int) Math.round(32 * (right[i] + f * (right[i + 1] - right[i])));
        return l | r << 8;
    }

    private boolean pinch(int i) {
        return points[i].span >= 0 && left[i] + right[i] > left[i + 1] + right[i + 1] + distance[i + 1] - distance[i];
    }

    private int segment(double along) {
        int i = Arrays.binarySearch(distance, along);
        return Math.clamp(i < 0 ? -i - 2 : i, 0, distance.length - 2);
    }

    /** Pick a gap in the crowd, favouring the middle of the street. No grid survives in the positions. */
    private void scatter() {
        double extra = 0;
        for (int i = 1; i < count; i++) {
            int bits = mix(seed ^ (i + 1) * 0x9e3779b9);
            double earliest = tight[i - 1] + 0.018 + (bits & 255) * 0.00029;
            tight[i] = Double.POSITIVE_INFINITY;
            for (int trial = 0; trial < 32; trial++) {
                bits = mix(bits + 0x9e3779b9);
                double x = bits / 2147483648.0 * (0.81 + (bits >>> 8 & 255) * 0.00062);
                double lag = earliest;
                for (int j = i - 1; j >= 0 && tight[j] + 1.05 > lag; j--) {
                    lag = Math.max(lag, tight[j] + gap(Math.abs(side[j] - x) * 7));
                }
                if (lag < tight[i]) {
                    tight[i] = lag;
                    side[i] = x;
                }
                if (lag == earliest) break;
            }
            double tail = (double) i / count;
            extra += i < 3 ? 0.83 : i == 3 ? 3.1 : 0.029 + 0.115 * tail * tail;
            if (count >= 24 && i >= count - 3) extra += 2 + (bits & 255) / 128.0;
            loose[i] = tight[i] + extra;
        }
    }

    private static double gap(double across) {
        return Math.clamp(1.52 - 0.96 * across, 0, 1.05);
    }

    /** Cache a front-to-back pass at one instant. Skipping a shot walker must not shift those behind it. */
    private final class Positions {
        final double[] along = new double[count], width = new double[count], entered = new double[count];
        double clock = Double.NaN;
        int done;

        double at(int index, double time, double[] lag) {
            if (clock != time) {
                clock = time;
                done = 0;
            }
            while (done <= index) {
                int i = done++;
                double s = time - lag[i];
                // The missing prefix keeps its old spacing. It cannot start queuing on a newly joined road.
                boolean passed = junction >= 0 && i < (points[junction].span >>> 16);
                for (int k = 0; k < exits.size(); k++) {
                    Exit exit = exits.get(k);
                    if (s <= exit.distance || passed && exit.distance >= distance[junction]) break;
                    s = Math.min(s, exit.distance + Math.max(0, (time - exit.distance - exit.delay[i]) * 1.12));
                }
                if (i > 0) s = Math.min(s, along[i - 1] - 0.01);
                for (int j = i - 1; j >= 0 && along[j] - s < 1.05; j--) {
                    double apart = Math.abs(side[i] - side[j]);
                    s = Math.min(s, along[j] - Math.min(1.05, gap(apart * width[j]) + entered[j]));
                }
                along[i] = s;
                if (passed && s >= distance[junction]) {
                    width[i] = (left[junction] + right[junction]) * 0.5;
                    entered[i] = 0;
                    continue;
                }
                int k = segment(s);
                double f = Math.clamp((s - distance[k]) / (distance[k + 1] - distance[k]), 0, 1);
                // At a sudden turn onto a bridge, wait at the lip until the preceding walker has cleared it.
                entered[i] = pinch(k) ? Math.max(0, s - distance[k]) : 0;
                if (entered[i] > 0) f = 0;
                width[i] = (left[k] + right[k]) * (1 - f) * 0.5 + (left[k + 1] + right[k + 1]) * f * 0.5;
            }
            return along[index];
        }
    }

    /** The front may already be queuing for a narrow spot when the last real place fills. */
    double stop(int index, double along, double clock) {
        double low = along + tight[index], high = clock;
        for (int i = 0; i < 32 && high - low > 1e-8; i++) {
            double mid = (low + high) / 2;
            if (waiting.at(index, mid, tight) > along) high = mid;
            else low = mid;
        }
        return high;
    }

    public boolean place(int index, double free, double packed, boolean stopped, Walker out) {
        double a = moving.at(index, free, loose), b = waiting.at(index, packed, tight);
        out.along = Math.min(a, b);
        out.walking = !stopped || a < b - 1e-7;
        if (out.along < start() || out.along > length()) return false;
        int i = segment(out.along);
        out.segment = i;
        Point from = points[i], to = points[i + 1];
        double f = (out.along - distance[i]) / (distance[i + 1] - distance[i]);
        double dx = forwardX[i] + f * (forwardX[i + 1] - forwardX[i]);
        double dz = forwardZ[i] + f * (forwardZ[i + 1] - forwardZ[i]);
        double across = pinch(i) ? Math.max(0, (f - 0.4) / 0.6) : f;
        double l = left[i] + across * (left[i + 1] - left[i]);
        double r = right[i] + across * (right[i + 1] - right[i]);
        double angle = 0.49 * out.along + side[index] * 2.1 + seed * 0.00001;
        double cross = 0.944 * side[index] + 0.056 * Math.sin(angle);
        out.width = (l + r) * 0.5;
        out.offset = (r - l) * 0.5 + out.width * cross;
        out.centerX = from.x + f * (to.x - from.x);
        out.centerZ = from.z + f * (to.z - from.z);
        out.x = out.centerX - dz * out.offset;
        out.z = out.centerZ + dx * out.offset;
        out.y = (f < 0.5 ? from : to).floor((int) Math.round(out.offset));
        double turn = 0.49 * 0.056 * out.width * Math.cos(angle);
        double length = distance[i + 1] - distance[i];
        double slope = ((right[i + 1] - right[i]) * (1 + cross) - (left[i + 1] - left[i]) * (1 - cross)) * 0.5;
        if (!pinch(i)) turn += slope / length;
        else if (f > 0.4) turn += slope / (0.6 * length);
        out.yaw = (float) Math.toDegrees(Math.atan2(-dx + dz * turn, dz + dx * turn));
        int bits = mix(seed ^ (index + 1) * 0x9e3779b9);
        out.phase = (bits >>> 16) / 65536F;
        out.rate = (8 + (bits & 255) % 5) * 0.1F;
        out.look = mix(bits);
        return true;
    }

    private static int mix(int x) {
        x = (x ^ x >>> 16) * 0x7feb352d;
        x = (x ^ x >>> 15) * 0x846ca68b;
        return x ^ x >>> 16;
    }

    /** A repeated cross section costs nothing. The coordinates are signed deltas in sixteenths. */
    int[] encode() {
        int[] data = new int[points.length * 4 + 6];
        data[0] = seed;
        data[1] = count;
        data[2] = Float.floatToIntBits((float) start());
        int x = data[3] = fixed(points[0].x), y = data[4] = fixed(points[0].y), z = data[5] = fixed(points[0].z);
        int n = 6;
        long ground = 0;
        for (Point p : points) {
            int delta = (fixed(p.x) - x & 1023) | (fixed(p.y) - y & 1023) << 10 | (fixed(p.z) - z & 1023) << 20;
            if (p.span >= 0) delta |= 1 << 30;
            data[n++] = p.ground == ground ? delta : delta | Integer.MIN_VALUE;
            if (p.ground != ground) {
                ground = p.ground;
                data[n++] = (int) ground;
                data[n++] = (int) (ground >>> 32);
            }
            if (p.span >= 0) data[n++] = p.span;
            x = fixed(p.x);
            y = fixed(p.y);
            z = fixed(p.z);
        }
        return Arrays.copyOf(data, n);
    }

    private static int fixed(double value) {
        return (int) Math.round(value * 16);
    }

    static Walkers decode(int[] data) {
        int x = data[3], y = data[4], z = data[5];
        long ground = 0;
        List<Point> path = new ArrayList<>();
        for (int i = 6; i < data.length; i++) {
            int d = data[i];
            x += d << 22 >> 22;
            y += d << 12 >> 22;
            z += d << 2 >> 22;
            if (d < 0) ground = Integer.toUnsignedLong(data[++i]) | (long) data[++i] << 32;
            path.add(new Point(x / 16.0, y / 16.0, z / 16.0, ground, (d & 1 << 30) == 0 ? -1 : data[++i]));
        }
        return new Walkers(path, data[0], data[1], Float.intBitsToFloat(data[2]));
    }
}
