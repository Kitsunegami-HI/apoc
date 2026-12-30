package dev.apoc.mobs.horde;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The same line and clock on both sides. Nothing about an individual has to be remembered as it walks. */
public final class Walkers {
    public static final double PACE = 1.7 / 20;
    public record Point(double x, double y, double z, int width) {}

    /** Reused by a whole pass, whether to draw them or to see who was hit. */
    public static final class Walker {
        public double x, y, z, along, offset, width, packed;
        private double loose, halfRow;
        public float yaw, phase;
        public int look, segment;
        public boolean walking;
    }

    private final Point[] points;
    private final double[] distance, forwardX, forwardZ;
    private final int lanes;
    private final int seed;
    private final int leader;
    private final double merge, firstPacked, firstLoose;

    public Walkers(List<Point> path, int seed) {
        this(path, seed, 0, lanes(path), -1, 0);
    }

    private static int lanes(List<Point> path) {
        return path.stream().mapToInt(p -> Math.min(4, 1 + 2 * p.width)).min().orElseThrow();
    }

    private Walkers(List<Point> path, int seed, double base, int lanes, int leader, double merge) {
        points = path.toArray(Point[]::new);
        this.seed = seed;
        this.lanes = lanes;
        this.leader = leader;
        this.merge = merge;
        Walker first = new Walker();
        if (leader >= 0) row(leader, first);
        firstPacked = first.packed;
        firstLoose = first.loose;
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
            Point a = points[Math.max(0, i - 1)], b = points[Math.max(1, i)];
            double len = Math.hypot(b.x - a.x, b.z - a.z);
            if (len == 0) continue;
            forwardX[i] = (b.x - a.x) / len;
            forwardZ[i] = (b.z - a.z) / len;
        }
    }

    public Point point(int i) {
        return points[i];
    }

    public int size() {
        return points.length;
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

    /** Keep the ground still under the others when the leader changes course. */
    Walkers join(double tail, double head, List<Point> ahead, int front) {
        int first = segment(tail), last = segment(head);
        List<Point> path = new ArrayList<>();
        for (int i = first; i <= last; i++) path.add(points[i]);
        if (ahead.isEmpty()) {
            for (int i = last + 1; i < points.length; i++) path.add(points[i]);
        } else {
            Point a = points[last], b = points[last + 1];
            double f = (head - distance[last]) / (distance[last + 1] - distance[last]);
            double x = a.x + f * (b.x - a.x), z = a.z + f * (b.z - a.z);
            if (fixed(x) != fixed(a.x) || fixed(z) != fixed(a.z)) {
                path.add(new Point(x, a.y + f * (b.y - a.y), z, (int) Math.round(a.width + f * (b.width - a.width))));
            }
            path.addAll(ahead.subList(1, ahead.size()));
        }
        if (leader < 0 && !ahead.isEmpty() && lanes(ahead) < lanes) {
            return new Walkers(path, seed, distance[first], lanes, front, head);
        }
        return new Walkers(path, seed, distance[first], lanes, leader, merge);
    }

    private int segment(double along) {
        int i = Arrays.binarySearch(distance, along);
        return Math.clamp(i < 0 ? -i - 2 : i, 0, distance.length - 2);
    }

    /** The original rows also give everyone a place to wait when the road narrows. */
    private void row(int index, Walker out) {
        int groupSize = lanes * (lanes + 1) / 2;
        int group = index / groupSize, slot = index % groupSize, row = group * lanes;
        int n = 1 + Math.floorMod(mix(seed + group), lanes);
        while (slot >= n) {
            slot -= n;
            row++;
            n = n % lanes + 1;
        }
        int bits = mix(seed ^ (index + 1) * 0x9e3779b9);
        double lag = slot * 0.08 + (bits & 255) * 0.00025;
        out.packed = row * 1.05 + lag;
        out.loose = row * 1.48 + lag;
        out.phase = (bits >>> 16) / 65536F;
        out.look = mix(bits);
        out.offset = (slot - (n - 1) * 0.5) * 1.13 + ((bits >>> 8 & 255) - 128) / 800.0;
        out.halfRow = 0.57 * (n - 1) + 0.16;
    }

    /** The two clocks give the distance travelled freely and with the rows pressed together. */
    public boolean place(int index, double free, double packed, boolean stopped, Walker out) {
        row(index, out);
        double loose = free - out.loose, close = packed - out.packed;
        out.along = Math.min(loose, close);
        out.walking = !stopped || loose < close;
        if (leader >= 0 && index >= leader) {
            // Each steps out of the old row in turn. Never move anyone back to make room.
            double wait = merge + firstPacked - out.packed;
            double gap = (index - leader) * 1.2;
            double through = Math.min(free - firstLoose, packed - firstPacked) - gap;
            if (out.along > wait) {
                out.along = Math.min(out.along, Math.max(wait, through));
                out.walking = through > wait && !stopped;
                out.packed = Math.min(packed - out.along, firstPacked + gap);
                out.offset *= Math.clamp(1 - (out.along - wait) / 3, 0, 1);
            }
        }
        if (out.along < start() || out.along > length()) return false;
        int i = segment(out.along);
        out.segment = i;
        Point a = points[i], b = points[i + 1];
        double f = (out.along - distance[i]) / (distance[i + 1] - distance[i]);
        double turn = Math.min(1, out.along - distance[i]);
        double dx = forwardX[i] + turn * (forwardX[i + 1] - forwardX[i]);
        double dz = forwardZ[i] + turn * (forwardZ[i + 1] - forwardZ[i]);
        out.width = a.width + f * (b.width - a.width);
        out.offset *= Math.min(1, out.width / out.halfRow);
        out.x = a.x + f * (b.x - a.x) - dz * out.offset;
        out.y = a.y + f * (b.y - a.y);
        out.z = a.z + f * (b.z - a.z) + dx * out.offset;
        out.yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return true;
    }

    private static int mix(int x) {
        x = (x ^ x >>> 16) * 0x7feb352d;
        x = (x ^ x >>> 15) * 0x846ca68b;
        return x ^ x >>> 16;
    }

    /** One word per point after the first. Deltas in sixteenths keep even a long street cheap to send. */
    int[] encode() {
        int[] data = new int[points.length + 7];
        data[0] = seed;
        data[1] = lanes;
        data[2] = Float.floatToIntBits((float) start());
        int x = data[3] = fixed(points[0].x), y = data[4] = fixed(points[0].y), z = data[5] = fixed(points[0].z);
        data[1] |= points[0].width << 8;
        data[6] = leader;
        data[7] = Float.floatToIntBits((float) merge);
        for (int i = 1; i < points.length; i++) {
            Point p = points[i];
            data[7 + i] = (fixed(p.x) - x & 1023) | (fixed(p.y) - y & 1023) << 10 | (fixed(p.z) - z & 1023) << 20 | p.width << 30;
            x = fixed(p.x);
            y = fixed(p.y);
            z = fixed(p.z);
        }
        return data;
    }

    private static int fixed(double value) {
        return (int) Math.round(value * 16);
    }

    static Walkers decode(int[] data) {
        int x = data[3], y = data[4], z = data[5];
        List<Point> path = new ArrayList<>();
        path.add(new Point(x / 16.0, y / 16.0, z / 16.0, data[1] >>> 8));
        for (int i = 8; i < data.length; i++) {
            int d = data[i];
            x += d << 22 >> 22;
            y += d << 12 >> 22;
            z += d << 2 >> 22;
            path.add(new Point(x / 16.0, y / 16.0, z / 16.0, d >>> 30));
        }
        return new Walkers(path, data[0], Float.intBitsToFloat(data[2]), data[1] & 255, data[6], Float.intBitsToFloat(data[7]));
    }
}
