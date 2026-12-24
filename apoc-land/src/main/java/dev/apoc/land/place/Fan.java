package dev.apoc.land.place;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** What one is to see of a place from one spot: a wedge from the eye, {@code wide} blocks across where it aims, and on beyond that. */
public record Fan(Vec3 from, Vec3 to, float wide) {
    /** How high one looks over the middle of a column, up to {@code beyond} blocks past the aim; NaN beside the wedge. What ends lower may stand there. */
    public double line(int x, int z, double beyond) {
        double dx = to.x - from.x, dz = to.z - from.z, far = Math.sqrt(dx * dx + dz * dz), px = x + 0.5 - from.x, pz = z + 0.5 - from.z;
        double along = (px * dx + pz * dz) / far, aside = Math.abs(px * dz - pz * dx) / far;
        return along < 0 || along > far + beyond || aside > 0.5 + wide / 2 * along / far ? Double.NaN : from.y + (to.y - from.y) * along / far;
    }

    /** Whether any of {@code box} is in it, across. */
    public boolean meets(BoundingBox box, double beyond) {
        for (int x = box.minX(); ; x = Math.min(x + 4, box.maxX())) {
            for (int z = box.minZ(); ; z = Math.min(z + 4, box.maxZ())) {
                if (!Double.isNaN(line(x, z, beyond))) return true;
                if (z == box.maxZ()) break;
            }
            if (x == box.maxX()) return false;
        }
    }
}
