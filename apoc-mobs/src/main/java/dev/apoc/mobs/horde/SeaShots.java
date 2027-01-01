package dev.apoc.mobs.horde;

import dev.apoc.mobs.mixin.ProjectileHits;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What is shot into a {@link HordeSea} strikes the first it meets there ({@link Horde#strike(int)}): one that turns real is hit by the shot itself. */
final class SeaShots {
    /** How far from a shot's way one is still hit, and how tall they are, in blocks; and how much lower the ground may be than it looks, far off. */
    private static final double NEAR = 0.5, TALL = 2, LOW = 1.5;
    private static final double REACH = 220;

    private SeaShots() {}

    static void check(ServerLevel level, Horde horde) {
        HordeSea sea = horde.sea;
        if (sea.leaving()) return;
        Cells cells = null;
        for (Projectile shot : level.getEntitiesOfClass(Projectile.class, new AABB(sea.blockPosition()).inflate(REACH, 160, REACH))) {
            Vec3 from = shot.position(), to = from.add(shot.getDeltaMovement());
            if (from.distanceToSqr(to) < 0.25 || shot instanceof AbstractArrow arrow && arrow.isNoPhysics()) continue;
            to = new LoadedBlocks(level).clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot)).getLocation();
            if (cells == null) cells = new Cells(sea);
            double[] along = {1};
            // Somebody real may stand before it.
            for (Entity e : level.getEntities(shot, new AABB(from, to).inflate(1), ((ProjectileHits) shot)::apoc_mobs$canHit)) {
                Vec3 contact = e.getBoundingBox().inflate(0.3).clip(from, to).orElse(null);
                if (contact != null) along[0] = Math.min(along[0], Math.sqrt(from.distanceToSqr(contact) / from.distanceToSqr(to)));
            }
            int hit = cells.first(from, to, along[0]);
            if (hit < 0) continue;
            if (!horde.strike(hit)) shot.discard();
            if (horde.sea == null) return;
        }
    }

    /** All of them this tick, by the square of four blocks they stand on. */
    private static final class Cells {
        private static final int ACROSS = 128, SIZE = 4;
        private final HordeSea sea;
        private final int[] head = new int[ACROSS * ACROSS], next;
        private final float[] x, z;
        private final Tide.One one = new Tide.One();

        Cells(HordeSea sea) {
            this.sea = sea;
            int count = sea.count();
            next = new int[count];
            x = new float[count];
            z = new float[count];
            for (int i = 0; i < count; i++) {
                if (!sea.has(i) || !sea.stands(i, one)) continue;
                x[i] = one.x;
                z[i] = one.z;
                int cell = cell(one.x, one.z);
                if (cell < 0) continue;
                next[i] = head[cell];
                head[cell] = i + 1;
            }
        }

        private static int cell(double x, double z) {
            int cx = Mth.floor(x / SIZE) + ACROSS / 2, cz = Mth.floor(z / SIZE) + ACROSS / 2;
            return cx < 0 || cz < 0 || cx >= ACROSS || cz >= ACROSS ? -1 : cx * ACROSS + cz;
        }

        /** The first of them on the way from {@code from} to {@code to}, no further along it than {@code first}; -1 for none. */
        int first(Vec3 from, Vec3 to, double first) {
            double fx = from.x - sea.getX(), fz = from.z - sea.getZ(), dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
            double flat = Math.hypot(dx, dz);
            int steps = Math.max(1, Mth.ceil(flat / SIZE));
            int best = -1;
            for (int s = 0; s <= steps && best < 0; s++) {
                double at = (double) s / steps;
                for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) {
                    int cell = cell(fx + dx * at + ox * SIZE, fz + dz * at + oz * SIZE);
                    for (int i = cell < 0 ? 0 : head[cell]; i != 0; i = next[i - 1]) {
                        int who = i - 1;
                        if (!sea.has(who)) continue;
                        double along = flat == 0 ? 0 : Mth.clamp(((x[who] - fx) * dx + (z[who] - fz) * dz) / (flat * flat), 0, 1);
                        double mx = fx + dx * along - x[who], mz = fz + dz * along - z[who];
                        if (along >= first || mx * mx + mz * mz > NEAR * NEAR) continue;
                        one.x = x[who];
                        one.z = z[who];
                        double y = from.y + dy * along, ground = sea.on(one).y;
                        // Straight down on it, it is the way itself that is as long as they are tall.
                        if (flat < 0.5 ? Math.max(from.y, to.y) < ground || Math.min(from.y, to.y) > ground + TALL : y < ground - LOW || y > ground + TALL) continue;
                        first = along;
                        best = who;
                    }
                }
            }
            return best;
        }
    }
}
