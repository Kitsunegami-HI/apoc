package dev.apoc.companion.ragdoll;

import java.util.Arrays;

/**
 * A box of terrain the ragdoll lies on, axis-aligned in the solver's frame: from {@code a} (least x, y, z) to {@code b}
 * (greatest), model units (32 a block). In the game the frame is the world's axes; in the lead's tests, her scene's.
 */
public record Box(double[] a, double[] b) {
    public Box(double ax, double ay, double az, double bx, double by, double bz) {
        this(new double[] {ax, ay, az}, new double[] {bx, by, bz});
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Box other && Arrays.equals(a, other.a) && Arrays.equals(b, other.b);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(a) + Arrays.hashCode(b);
    }

    @Override
    public String toString() {
        return "Box" + Arrays.toString(a) + Arrays.toString(b);
    }
}
