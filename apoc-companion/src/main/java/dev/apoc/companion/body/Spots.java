package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Aiming;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.LineOfFire;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.Terrain;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where exactly a companion stands for her job: a spot about its anchor she can stand on that is no doorway (no one stops
 * in one), in no armed squad player's line of fire, not on another companion's spot nor in a player's way; nearest the
 * anchor and her, high where her job wants height, and, where she is to watch, with the clearest view her way.
 */
public final class Spots {
    /** How near another's spot or a player she will not stand (blocks). */
    static final double APART = 1.3, CLEAR_OF_PLAYERS = 1.4;
    /** How near another's spot she will stand in a stack, shoulder to shoulder (blocks). */
    public static final double TIGHT = 0.9;
    /** How far ahead of a moving player his way is kept clear (blocks). */
    static final double HIS_WAY = 3;
    /** How far she looks along her watch to rate a spot's view (blocks). */
    static final double VIEW = 16;

    private Spots() {}

    /**
     * A spot for {@code her} within {@code radius} blocks of {@code anchor}; null for none.
     *
     * @param high whether higher is better
     * @param yaw  which way she watches from it, for {@code view}
     * @param view whether to rate the spots by how far she sees that way
     */
    public static @Nullable BlockPos pick(CompanionEntity her, @Nullable SquadBrain brain, Vec3 anchor, double radius, boolean high, float yaw, boolean view) {
        return pick(her, brain, anchor, radius, high, yaw, view, APART, false);
    }

    /**
     * As {@link #pick}, keeping {@code apart} from the others' spots (shoulder to shoulder in a stack), and, with
     * {@code doors}, out of the cell in front of a doorway or just behind it too (the fatal funnel: in a stack and going in).
     */
    public static @Nullable BlockPos pick(CompanionEntity her, @Nullable SquadBrain brain, Vec3 anchor, double radius, boolean high, float yaw, boolean view,
                                          double apart, boolean doors) {
        BlockPos centre = BlockPos.containing(anchor);
        int r = (int) Math.ceil(radius);
        int down = high ? 2 : 3, up = high ? 5 : 3;
        record Spot(BlockPos pos, double score) {}
        List<Spot> found = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double off = Math.hypot(centre.getX() + 0.5 + dx - anchor.x, centre.getZ() + 0.5 + dz - anchor.z);
                if (off > radius + 0.5) continue;
                for (int dy = -down; dy <= up; dy++) {
                    BlockPos pos = centre.offset(dx, dy, dz);
                    if (!ok(her, brain, pos, apart, doors)) continue;
                    double rise = pos.getY() - anchor.y;
                    double score = -off - (high ? -0.6 * Math.max(0, rise) + 0.3 * Math.max(0, -rise) : 0.4 * Math.abs(rise))
                            - 0.1 * Math.sqrt(her.distanceToSqr(Vec3.atBottomCenterOf(pos)));
                    found.add(new Spot(pos, score));
                }
            }
        }
        if (found.isEmpty()) return null;
        found.sort(Comparator.comparingDouble(s -> -s.score()));
        if (!view) return found.getFirst().pos();
        Spot best = null;
        double most = Double.NEGATIVE_INFINITY;
        Vec3 way = Formation.travel(yaw);
        for (Spot s : found.subList(0, Math.min(8, found.size()))) {
            Vec3 eye = Vec3.atBottomCenterOf(s.pos()).add(0, her.getEyeHeight(), 0);
            double seen = (Terrain.clear(her.level(), eye, way, VIEW) + 0.5 * Terrain.clear(her.level(), eye, Formation.travel(yaw - 25), VIEW)
                    + 0.5 * Terrain.clear(her.level(), eye, Formation.travel(yaw + 25), VIEW)) / (2 * VIEW);
            double score = s.score() + 2.0 * seen;
            if (score > most) {
                most = score;
                best = s;
            }
        }
        return best.pos();
    }

    /** Whether {@code her} may stand at {@code pos}: standable, no doorway, no one's line of fire, nobody's spot. */
    public static boolean ok(CompanionEntity her, @Nullable SquadBrain brain, BlockPos pos) {
        return ok(her, brain, pos, APART, false);
    }

    /** As {@link #ok}, {@code apart} from the others' spots, and with {@code doors} out of a doorway's funnel too. */
    public static boolean ok(CompanionEntity her, @Nullable SquadBrain brain, BlockPos pos, double apart, boolean doors) {
        if (!Terrain.standable(her, pos) || Terrain.doorway(her.level(), pos) || doors && Terrain.beforeDoorway(her.level(), pos)) return false;
        Vec3 feet = Vec3.atBottomCenterOf(pos);
        return brain == null || clear(her, brain, feet, apart);
    }

    /** Whether one standing at {@code feet} is clear of the squad's players (their lines of fire and their ways) and of the others' spots. */
    public static boolean clear(CompanionEntity her, SquadBrain brain, Vec3 feet) {
        return clear(her, brain, feet, APART);
    }

    /** As {@link #clear}, keeping {@code apart} from the others' spots. */
    public static boolean clear(CompanionEntity her, SquadBrain brain, Vec3 feet, double apart) {
        AABB body = her.getDimensions(her.getPose()).makeBoundingBox(feet);
        for (ServerPlayer p : brain.players()) {
            if (Aiming.armed(p) && LineOfFire.in(p.getEyePosition(), p.getLookAngle(), body)) return false;
            // In a stack a player stands shoulder to shoulder with them too.
            double clear = apart < APART ? 0.8 : CLEAR_OF_PLAYERS;
            if (p.position().distanceToSqr(feet) < clear * clear) return false;
            var leader = brain.leaderOf(p.getUUID());
            if (leader != null && leader.paceNow() > 0.03 && near(feet, p.position(), p.position().add(leader.travel().scale(HIS_WAY)), 1.0)) return false;
        }
        for (Vec3 other : brain.board().claimedBy(her.getUUID())) if (other.distanceToSqr(feet) < apart * apart) return false;
        // Shoulder to shoulder, one a little off her own spot does not keep another from the next.
        double near = apart < APART ? 0.5 : 0.8;
        for (Entity e : brain.members()) if (e != her && e.position().distanceToSqr(feet) < near * near) return false;
        return true;
    }

    /** Whether {@code p} is within {@code d} of the segment from {@code a} to {@code b} (level with the ground). */
    static boolean near(Vec3 p, Vec3 a, Vec3 b, double d) {
        double ax = b.x - a.x, az = b.z - a.z, len = ax * ax + az * az;
        double t = len < 1e-6 ? 0 : Math.max(0, Math.min(1, ((p.x - a.x) * ax + (p.z - a.z) * az) / len));
        double x = a.x + ax * t - p.x, z = a.z + az * t - p.z;
        return x * x + z * z < d * d;
    }

    /** The squad player in whose line of fire {@code her} herself stands (one aiming, if {@code aimingOnly}); null for none. */
    public static @Nullable ServerPlayer inLineOfFire(CompanionEntity her, SquadBrain brain, boolean aimingOnly) {
        for (ServerPlayer p : brain.players()) {
            if (aimingOnly ? !Aiming.aiming(p) : !Aiming.armed(p)) continue;
            if (LineOfFire.in(p.getEyePosition(), p.getLookAngle(), her.getBoundingBox())) return p;
        }
        return null;
    }
}
