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
        public float yaw, phase;
        public int look, segment;
        public boolean walking;
    }

    private final Point[] points;
    private final double[] distance, forwardX, forwardZ;
    private final int lanes;
    private final int seed;

    public Walkers(List<Point> path, int seed) {
        this(path, seed, 0, path.stream().mapToInt(p -> Math.min(4, 1 + 2 * p.width)).min().orElseThrow());
    }

    private Walkers(List<Point> path, int seed, double base, int lanes) {
        points = path.toArray(Point[]::new);
        this.seed = seed;
        this.lanes = lanes;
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

    /** Keep the ground still under the others when the leader changes course. */
    Walkers join(double tail, double head, List<Point> ahead) {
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
        return new Walkers(path, seed, distance[first], lanes);
    }

    private int segment(double along) {
        int i = Arrays.binarySearch(distance, along);
        return Math.clamp(i < 0 ? -i - 2 : i, 0, distance.length - 2);
    }

    /** Rows of one to four in a different order in each group. The two clocks are how far the first could
     * have gone freely and how far it could have gone with everyone a block apart behind it. */
    public boolean place(int index, double free, double packed, boolean stopped, Walker out) {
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
        double loose = free - row * 1.48 - lag;
        double close = packed - out.packed;
        out.along = Math.min(loose, close);
        out.walking = !stopped || loose < close;
        if (out.along < start() || out.along > length()) return false;
        int i = segment(out.along);
        out.segment = i;
        Point a = points[i], b = points[i + 1];
        double f = (out.along - distance[i]) / (distance[i + 1] - distance[i]);
        double turn = Math.min(1, out.along - distance[i]);
        double dx = forwardX[i] + turn * (forwardX[i + 1] - forwardX[i]);
        double dz = forwardZ[i] + turn * (forwardZ[i + 1] - forwardZ[i]);
        out.width = a.width + f * (b.width - a.width);
        double across = (slot - (n - 1) * 0.5) * 1.13 + ((bits >>> 8 & 255) - 128) / 800.0;
        out.offset = across * Math.min(1, out.width / (0.57 * (n - 1) + 0.16));
        out.x = a.x + f * (b.x - a.x) - dz * out.offset;
        out.y = a.y + f * (b.y - a.y);
        out.z = a.z + f * (b.z - a.z) + dx * out.offset;
        out.yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        out.phase = (bits >>> 16) / 65536F;
        out.look = mix(bits);
        return true;
    }

    private static int mix(int x) {
        x = (x ^ x >>> 16) * 0x7feb352d;
        x = (x ^ x >>> 15) * 0x846ca68b;
        return x ^ x >>> 16;
    }

    /** One word per point after the first. Deltas in sixteenths keep even a long street cheap to send. */
    int[] encode() {
        int[] data = new int[points.length + 5];
        data[0] = seed;
        data[1] = lanes;
        data[2] = Float.floatToIntBits((float) start());
        int x = data[3] = fixed(points[0].x), y = data[4] = fixed(points[0].y), z = data[5] = fixed(points[0].z);
        data[1] |= points[0].width << 8;
        for (int i = 1; i < points.length; i++) {
            Point p = points[i];
            data[5 + i] = (fixed(p.x) - x & 1023) | (fixed(p.y) - y & 1023) << 10 | (fixed(p.z) - z & 1023) << 20 | p.width << 30;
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
        for (int i = 6; i < data.length; i++) {
            int d = data[i];
            x += d << 22 >> 22;
            y += d << 12 >> 22;
            z += d << 2 >> 22;
            path.add(new Point(x / 16.0, y / 16.0, z / 16.0, d >>> 30));
        }
        return new Walkers(path, data[0], Float.intBitsToFloat(data[2]), data[1] & 255);
    }
}
