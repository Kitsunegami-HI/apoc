package dev.apoc.ark.boat;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Moving a box among the solid ones of a boat, in the boat's space, where they stand still: as vanilla moves one among blocks. */
final class Boxes {
    private static final double E = 1.0E-7;

    private Boxes() {}

    /** {@code v} as far as {@code box} gets with it among {@code solid}, stepping up as vanilla has it; {@code v} itself if nothing is in its way. */
    static Vec3 slide(List<AABB> solid, AABB box, Vec3 v, double step, boolean onGround) {
        AABB region = box.expandTowards(v).inflate(0.01).expandTowards(0, step, 0);
        List<AABB> near = solid.stream().filter(b -> b.intersects(region)).toList();
        if (near.isEmpty()) return v;
        Vec3 got = among(near, box, v);
        boolean blocked = got.x != v.x || got.z != v.z, landed = v.y < 0 && got.y != v.y;
        if (step > 0 && blocked && (landed || onGround)) {
            AABB from = landed ? box.move(0, got.y, 0) : box;
            double[] heights = near.stream().mapToDouble(b -> b.maxY - from.minY).filter(h -> h > E && h <= step).sorted().distinct().toArray();
            for (double h : heights) {
                Vec3 up = among(near, from, new Vec3(v.x, h, v.z));
                if (up.horizontalDistanceSqr() > got.horizontalDistanceSqr() + 1.0E-12) return up.add(0, from.minY - box.minY, 0);
            }
        }
        return got.equals(v) ? v : got;
    }

    private static Vec3 among(List<AABB> boxes, AABB b, Vec3 v) {
        double x = v.x, y = v.y, z = v.z;
        if (y != 0) {
            for (AABB o : boxes) if (over(b.minX, b.maxX, o.minX, o.maxX) && over(b.minZ, b.maxZ, o.minZ, o.maxZ)) y = clip(b.minY, b.maxY, o.minY, o.maxY, y);
            b = b.move(0, y, 0);
        }
        boolean zFirst = Math.abs(x) < Math.abs(z);
        for (int i = 0; i < 2; i++) {
            if ((i == 0) == zFirst) {
                for (AABB o : boxes) if (over(b.minX, b.maxX, o.minX, o.maxX) && over(b.minY, b.maxY, o.minY, o.maxY)) z = clip(b.minZ, b.maxZ, o.minZ, o.maxZ, z);
                b = b.move(0, 0, z);
            } else {
                for (AABB o : boxes) if (over(b.minY, b.maxY, o.minY, o.maxY) && over(b.minZ, b.maxZ, o.minZ, o.maxZ)) x = clip(b.minX, b.maxX, o.minX, o.maxX, x);
                b = b.move(x, 0, 0);
            }
        }
        return new Vec3(x, y, z);
    }

    private static boolean over(double a0, double a1, double b0, double b1) {
        return a1 > b0 + E && a0 < b1 - E;
    }

    private static double clip(double a0, double a1, double b0, double b1, double d) {
        if (d > 0 && a1 <= b0 + E) return Math.min(d, Math.max(0, b0 - a1));
        if (d < 0 && a0 >= b1 - E) return Math.max(d, Math.min(0, b1 - a0));
        return d;
    }

    /** The shortest way out of {@code solid} for {@code box}, zero if it is in none. */
    static Vec3 out(List<AABB> solid, AABB box) {
        Vec3 all = Vec3.ZERO;
        for (int i = 0; i < 4; i++) {
            AABB b = box.move(all), in = b.deflate(1.0E-4);
            AABB o = solid.stream().filter(s -> s.intersects(in)).findFirst().orElse(null);
            if (o == null) break;
            double[] by = {o.minX - b.maxX, o.maxX - b.minX, o.minY - b.maxY, o.maxY - b.minY, o.minZ - b.maxZ, o.maxZ - b.minZ};
            int least = 0;
            for (int k = 1; k < 6; k++) if (Math.abs(by[k]) < Math.abs(by[least])) least = k;
            all = all.add(least < 2 ? by[least] : 0, least == 2 || least == 3 ? by[least] : 0, least > 3 ? by[least] : 0);
        }
        return all;
    }

    /** Whether {@code box} is in any of {@code solid}. */
    static boolean in(List<AABB> solid, AABB box) {
        for (AABB o : solid) if (o.intersects(box)) return true;
        return false;
    }
}
