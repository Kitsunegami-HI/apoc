package dev.apoc.companion.ragdoll;

/**
 * The vector and quaternion arithmetic of the lead's reference solver ({@code physics.js}, V9 and V10), operation for
 * operation, so the port gives the same numbers: vectors are {@code double[3]}, quaternions {@code double[4]} as
 * {x, y, z, w}; every function returns a new array and never changes its arguments. Sine, cosine and atan2 are
 * {@link StrictMath}'s (fdlibm, as V8's are); hypot is V8's.
 */
public final class Maths {
    public static final double RAD = Math.PI / 180;
    public static final double[] ZERO = {0, 0, 0};

    private Maths() {}

    public static double[] v(double x, double y, double z) {
        return new double[] {x, y, z};
    }

    public static double[] sum(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    public static double[] sub(double[] a, double[] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    public static double[] mul(double[] a, double k) {
        return new double[] {a[0] * k, a[1] * k, a[2] * k};
    }

    public static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    /** {@code a + k b}. */
    public static double[] add(double[] a, double[] b, double k) {
        return new double[] {a[0] + k * b[0], a[1] + k * b[1], a[2] + k * b[2]};
    }

    public static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    /** JavaScript's {@code x || 1}: 1 for 0 or NaN. */
    static double orOne(double x) {
        return x == 0 || Double.isNaN(x) ? 1 : x;
    }

    public static double[] unit(double[] a) {
        return mul(a, 1 / orOne(len(a)));
    }

    public static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    public static double clamp(double a, double l, double h) {
        return Math.max(l, Math.min(h, a));
    }

    /** {@code a + t (b - a)}. */
    public static double[] mixV(double[] a, double[] b, double t) {
        return add(a, sub(b, a), t);
    }

    public static double[] qmul(double[] p, double[] r) {
        double a = p[0], b = p[1], c = p[2], d = p[3], x = r[0], y = r[1], z = r[2], w = r[3];
        return new double[] {a * w + d * x + b * z - c * y, b * w + d * y + c * x - a * z, c * w + d * z + a * y - b * x, d * w - a * x - b * y - c * z};
    }

    public static double[] inv(double[] q) {
        return new double[] {-q[0], -q[1], -q[2], q[3]};
    }

    /** {@code v} turned by {@code q}. */
    public static double[] rot(double[] q, double[] v) {
        double[] t = cross(q, v);
        return add(add(v, t, 2 * q[3]), cross(q, t), 2);
    }

    /** The turn about {@code v} by its length (radians). */
    public static double[] exp(double[] v) {
        double a = .5 * len(v), s = a < 1e-8 ? .5 : .5 * StrictMath.sin(a) / a;
        return new double[] {v[0] * s, v[1] * s, v[2] * s, StrictMath.cos(a)};
    }

    /** The axis times the angle of a turn (the shorter way). */
    public static double[] log(double[] q) {
        double a = len(q);
        return mul(q, (q[3] < 0 ? -2 : 2) * StrictMath.atan2(a, Math.abs(q[3])) / orOne(a));
    }

    public static double[] norm(double[] q) {
        double s = 1 / Math.sqrt(dot(q, q) + q[3] * q[3]);
        return new double[] {q[0] * s, q[1] * s, q[2] * s, q[3] * s};
    }

    /** A rotation matrix (rows) as a quaternion. */
    public static double[] fromMat(double[][] m) {
        double w = Math.sqrt(Math.max(1e-12, 1 + m[0][0] + m[1][1] + m[2][2])) * .5;
        return norm(new double[] {(m[2][1] - m[1][2]) / (4 * w), (m[0][2] - m[2][0]) / (4 * w), (m[1][0] - m[0][1]) / (4 * w), w});
    }

    /** The turn of {@code q} about axis {@code i}, in (-pi, pi]. */
    public static double twist(double[] q, int i) {
        double a = 2 * StrictMath.atan2(q[i], q[3]);
        return (a + 3 * Math.PI) % (2 * Math.PI) - Math.PI;
    }

    /** V8's {@code Math.hypot} of two (Kahan summation of the squares scaled by the larger). */
    public static double hypot(double x, double y) {
        double ax = Math.abs(x), ay = Math.abs(y);
        if (Double.isInfinite(ax) || Double.isInfinite(ay)) return Double.POSITIVE_INFINITY;
        if (Double.isNaN(ax) || Double.isNaN(ay)) return Double.NaN;
        double max = Math.max(ax, ay);
        if (max == 0) return 0;
        double sum = 0, compensation = 0;
        for (double v : new double[] {ax, ay}) {
            double n = v / max;
            double summand = n * n - compensation;
            double preliminary = sum + summand;
            compensation = (preliminary - sum) - summand;
            sum = preliminary;
        }
        return Math.sqrt(sum) * max;
    }

    public static double[] copy(double[] a) {
        return a.clone();
    }
}
