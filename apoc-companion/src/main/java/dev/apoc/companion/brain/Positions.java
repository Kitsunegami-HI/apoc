package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.body.Spots;
import dev.apoc.companion.character.Specialty;
import dev.apoc.mobs.bandit.Gunhand;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Where a companion fights from (the squad AI plan, 六: 选位置, after CryEngine's tactical point system). The points looked
 * at are along block edges and by cover (and a sparse grid of open ground), within {@link #REACH} blocks of her, or
 * {@link #REACH_FAR} for a marksman or a support or one with such a weapon. Left out: a point in a squad player's line of
 * fire or way, a doorway, one out of her
 * leash (her player 16 blocks, the marksman 24; a point held, 8), one within {@link PositionScore#APART} of another's or
 * on the line another fires along, or one from which she would fire past one of the squad. The rest are scored
 * ({@link PositionScore}); the best is hers, and she claims it on the blackboard.
 */
public final class Positions {
    public static final double REACH = 12, REACH_FAR = 20;
    /** How many points are looked at closely, at most; against how many of the enemies. */
    static final int MOST = 48, ENEMIES = 3;
    /** Heights over her feet: her eyes standing and crouching; her head and chest standing; her head crouching. */
    public static final double EYE_STAND = 1.3, EYE_CROUCH = 0.85, HEAD_STAND = 1.45, CHEST = 1.0, HEAD_CROUCH = 0.95;
    /** How far a shooter's eyes are looked for, for cover from it (blocks). */
    static final double SHOOTER_REACH = 64;

    /**
     * A point to fight from.
     *
     * @param spot   where she stands
     * @param cover  what it gives her against her main threat
     * @param peek   how she gets a shot from it: rising over low cover, leaning out from a high wall, or none (she shoots
     *               from where she stands, or does not see her target from it)
     * @param leanAt where she leans out to, for a lean; null otherwise
     * @param sees   whether she can shoot her target (or watch her side) from it
     */
    public record Pick(BlockPos spot, Stances.Cover cover, Doing.Lean peek, @Nullable BlockPos leanAt, boolean sees, double score) {}

    /** An enemy as the points are weighed against it: its eyes, whether it shoots, what it counts for. */
    private record Foe(Vec3 eye, boolean shoots, double weight) {}

    private record Candidate(BlockPos pos, double first) {}

    private Positions() {}

    /** For tests' messages: how the last pick went, by how many points each step left (the server's thread only). */
    public static String last = "";

    /** How far about her she looks for a point. */
    public static double reach(CompanionEntity her) {
        WeaponClass w = her.weapon();
        Specialty s = her.persona().specialty();
        return w == WeaponClass.MARKSMAN || w == WeaponClass.MG || s == Specialty.MARKSMAN || s == Specialty.SUPPORT ? REACH_FAR : REACH;
    }

    /**
     * The best point for {@code her} at her fighting {@code job}, against {@code target} (null: she watches the job's way);
     * {@code current} is the point she has (it counts a little more); null when none may be taken.
     */
    public static @Nullable Pick pick(CompanionEntity her, SquadBrain brain, Job job, @Nullable LivingEntity target, @Nullable BlockPos current,
                                      boolean holdingFire, java.util.function.Predicate<BlockPos> avoid) {
        List<Pick> best = ranked(her, brain, job, target, current, holdingFire, avoid, 1);
        return best.isEmpty() ? null : best.getFirst();
    }

    /**
     * The {@code most} best points for {@code her}, as {@link #pick} weighs them, each she can stand on and get to, and each
     * at least {@link PositionScore#APART} from those before it: the choices an outside policy picks among (the squad AI's
     * learned tactics). The first is the one {@link #pick} gives.
     */
    public static List<Pick> ranked(CompanionEntity her, SquadBrain brain, Job job, @Nullable LivingEntity target, @Nullable BlockPos current,
                                    boolean holdingFire, java.util.function.Predicate<BlockPos> avoid, int most) {
        if (her.aboard() != null) return List.of();
        Level level = her.level();
        double reach = reach(her);
        Vec3 centre = job.anchor();
        double leash = Math.max(1.5, job.leash());
        Vec3 origin = clampFlat(her.position(), centre, leash);
        Blackboard.Known contact = target == null ? null : brain.board().known(target.getUUID());
        Vec3 aim = contact != null ? contact.at().add(0, target.getBbHeight() * Marksmanship.Part.CHEST.height, 0)
                : target != null ? Gunhand.point(target, Marksmanship.Part.CHEST)
                : origin.add(Formation.travel(job.yaw()).scale(16)).add(0, EYE_STAND, 0);
        List<Foe> foes = foes(brain, target, origin);
        boolean shooters = foes.stream().anyMatch(Foe::shoots);
        List<Vec3> others = new ArrayList<>(brain.board().claimedBy(her.getUUID()));
        for (ServerPlayer p : brain.players()) others.add(p.position());
        List<Vec3[]> lines = brain.board().linesBut(her.getUUID());
        Vec3 middle = middle(brain, her.getUUID());
        double foeY = foes.isEmpty() ? her.getY() : foes.stream().mapToDouble(f -> f.eye().y).average().orElse(her.getY() + 1.5) - 1.5;

        // The points: by cover and along edges, a sparse grid of the open, and where she is.
        BlockPos o = BlockPos.containing(origin);
        int r = (int) Math.ceil(reach), up = job.high() || her.persona().specialty() == Specialty.MARKSMAN || her.weapon() == WeaponClass.MARKSMAN ? 6 : 4;
        BlockPos herPos = her.blockPosition();
        List<Candidate> found = new ArrayList<>();
        int[] n = new int[8];
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                for (int dy = -3; dy <= up; dy++) {
                    BlockPos pos = o.offset(dx, dy, dz);
                    if (!cheapStand(level, pos)) continue;
                    n[0]++;
                    Vec3 feet = Vec3.atBottomCenterOf(pos);
                    if (Math.hypot(feet.x - centre.x, feet.z - centre.z) > leash + 0.5) continue;
                    n[1]++;
                    boolean mine = pos.equals(current) || pos.equals(herPos);
                    boolean wall = walled(level, pos), edge = edge(level, pos), grid = Math.floorMod(pos.getX(), 3) == 0 && Math.floorMod(pos.getZ(), 3) == 0;
                    if (!wall && !edge && !grid && !mine) continue;
                    n[2]++;
                    if (avoid.test(pos) || Terrain.doorway(level, pos) || !Spots.clear(her, brain, feet)) continue;
                    n[3]++;
                    if (PositionScore.spacing(feet, others) < PositionScore.APART) continue;
                    n[4]++;
                    if (crosses(feet, lines) || target != null && passes(feet.add(0, EYE_STAND, 0), aim, others)) continue;
                    n[5]++;
                    double travel = feet.distanceTo(her.position());
                    double band = target != null ? PositionScore.band(feet.distanceTo(aim), her.weapon()) : 0;
                    found.add(new Candidate(pos.immutable(), (wall ? 1.0 : 0) + (edge ? 0.3 : 0) + (mine ? 0.8 : 0) + band + 0.15 * Math.max(0, dy) - 0.05 * travel));
                }
            }
        }
        last = "stand " + n[0] + " leash " + n[1] + " shape " + n[2] + " clear " + n[3] + " apart " + n[4] + " lines " + n[5];
        if (found.isEmpty()) return List.of();
        found.sort(Comparator.comparingDouble(c -> -c.first()));
        PositionScore.Weights weights = PositionScore.weights(shooters, holdingFire);
        List<Pick> rated = new ArrayList<>();
        for (Candidate c : found.subList(0, Math.min(MOST, found.size()))) {
            rated.add(rate(her, c.pos(), foes, aim, target != null, weights, reach, current, others, middle, foeY));
        }
        rated.sort(Comparator.comparingDouble(p -> -p.score()));
        last += " rated " + rated.size() + (rated.isEmpty() ? "" : " best " + rated.getFirst().spot() + " " + rated.getFirst().cover() + " " + rated.getFirst().peek());
        // The best she can stand on and get to (a few tried: a way is costly to look for).
        List<Pick> out = new ArrayList<>(most);
        int tried = 0;
        for (Pick p : rated) {
            if (!Terrain.standable(her, p.spot())) continue;
            if (out.stream().anyMatch(q -> q.spot().distSqr(p.spot()) < PositionScore.APART * PositionScore.APART)) continue;
            if (p.spot().equals(current) || p.spot().equals(herPos) || reachable(her, p.spot())) {
                out.add(p);
                if (out.size() >= most) break;
                continue;
            }
            last += " no way to " + p.spot();
            if (++tried >= TRIES) break;
        }
        return out;
    }

    /** How many of the best points she looks for a way to, at most. */
    static final int TRIES = 3;

    /** Whether she has a way to {@code spot}. */
    private static boolean reachable(CompanionEntity her, BlockPos spot) {
        net.minecraft.world.level.pathfinder.Path path = her.getNavigation().createPath(spot, 0);
        return path != null && (path.canReach() || path.getEndNode() != null && path.getEndNode().distanceTo(spot) <= 1.5F);
    }

    /** Exposed ground scores below cover but remains an option on open maps. */
    private static Pick rate(CompanionEntity her, BlockPos pos, List<Foe> foes, Vec3 aim, boolean onTarget, PositionScore.Weights weights,
                                       double reach, @Nullable BlockPos current, List<Vec3> others, Vec3 middle, double foeY) {
        Level level = her.level();
        Vec3 feet = Vec3.atBottomCenterOf(pos);
        double covered = 0, weight = 0;
        int exposedTo = 0;
        Stances.Cover main = Stances.Cover.NONE;
        for (int i = 0; i < foes.size(); i++) {
            Foe f = foes.get(i);
            boolean high = blocked(level, f.eye(), feet.add(0, HEAD_STAND, 0)) && blocked(level, f.eye(), feet.add(0, CHEST, 0));
            boolean low = high || blocked(level, f.eye(), feet.add(0, HEAD_CROUCH, 0));
            Stances.Cover c = high ? Stances.Cover.HIGH : low ? Stances.Cover.LOW : Stances.Cover.NONE;
            if (i == 0) main = c;
            if (c == Stances.Cover.NONE && f.shoots() && f.eye().distanceTo(feet) <= SHOOTER_REACH && !coverBeside(level, pos, f.eye())) exposedTo++;
            covered += f.weight() * (high ? 1 : low ? 0.8 : 0);
            weight += f.weight();
        }
        double cover = weight <= 0 ? 0 : covered / weight;
        // How she gets a shot: over low cover, out from a high wall, or from where she stands.
        Doing.Lean peek = Doing.Lean.NONE;
        BlockPos leanAt = null;
        boolean sees;
        if (main == Stances.Cover.LOW) {
            sees = clear(level, feet.add(0, EYE_STAND, 0), aim);
            if (sees) peek = Doing.Lean.OVER;
        } else if (main == Stances.Cover.HIGH) {
            sees = false;
            Vec3 to = new Vec3(aim.x - feet.x, 0, aim.z - feet.z);
            Vec3 right = to.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : Formation.right(to.normalize());
            for (int side : new int[] {1, -1}) {
                BlockPos cell = BlockPos.containing(feet.add(right.scale(side)));
                if (cell.equals(pos) || !cheapStand(level, cell)) continue;
                if (clear(level, Vec3.atBottomCenterOf(cell).add(0, EYE_STAND, 0), aim)) {
                    sees = true;
                    peek = side > 0 ? Doing.Lean.RIGHT : Doing.Lean.LEFT;
                    leanAt = cell.immutable();
                    break;
                }
            }
        } else {
            sees = clear(level, feet.add(0, EYE_STAND, 0), aim) || clear(level, feet.add(0, EYE_CROUCH, 0), aim);
        }
        double peekScore = sees ? (main != Stances.Cover.NONE ? 1.0 : 0.6) : main != Stances.Cover.NONE ? 0.15 : 0;
        double distance = feet.distanceTo(aim);
        double band = onTarget ? PositionScore.band(distance, her.weapon()) : 0.5;
        double specialty = switch (her.persona().specialty()) {
            case MEDIC -> 1 - Math.min(1, Math.hypot(feet.x - middle.x, feet.z - middle.z) / 8);
            case MARKSMAN -> Math.min(1, Math.max(0, feet.y - foeY) / 4);
            case SUPPORT -> field(level, feet.add(0, EYE_STAND, 0), aim);
            case ASSAULT -> 1 - Math.min(1, distance / 25);
            case RECLAIMER -> 1 - Math.min(1, feet.distanceTo(middle) / 12);
            case BREACHER -> 0.5;
            case SCOUT -> field(level, feet.add(0, EYE_STAND, 0), aim)
                    * (1 - 0.5 * Math.min(1, feet.distanceTo(middle) / 16));
        };
        PositionScore.Features features = new PositionScore.Features(cover, peekScore, band, specialty, feet.distanceTo(her.position()),
                PositionScore.spacing(feet, others), feet.y - her.getY(), pos.equals(current));
        return new Pick(pos, main, peek, leanAt, sees, PositionScore.score(features, weights, reach) - 2.5 * exposedTo);
    }

    /** The enemies the points are weighed against: her target first, then those that shoot, then the nearest; a few. */
    private static List<Foe> foes(SquadBrain brain, @Nullable LivingEntity target, Vec3 from) {
        List<Blackboard.Known> known = brain.board().known();
        known.sort(Comparator.comparing((Blackboard.Known k) -> target == null || k.who() != target)
                .thenComparing(k -> !Threats.shoots(k.who()))
                .thenComparingDouble(k -> k.at().distanceToSqr(from)));
        List<Foe> out = new ArrayList<>();
        for (Blackboard.Known k : known.subList(0, Math.min(ENEMIES, known.size()))) {
            LivingEntity e = k.who();
            boolean inSight = e.isAlive() && e.position().distanceToSqr(k.at()) < 0.25;
            Vec3 eye = inSight ? e.getEyePosition() : k.at().add(0, e.getEyeHeight(), 0);
            boolean shoots = Threats.shoots(e);
            out.add(new Foe(eye, shoots, shoots ? 1.0 : 0.3));
        }
        return out;
    }

    /**
     * The middle of the squad, where its medic keeps (the squad AI plan, 三: 中间，紧跟玩家): its players, their own point;
     * the others' points count for a third as much.
     */
    private static Vec3 middle(SquadBrain brain, UUID but) {
        Vec3 sum = Vec3.ZERO;
        double n = 0;
        for (ServerPlayer p : brain.players()) {
            sum = sum.add(p.position());
            n++;
        }
        for (Vec3 c : brain.board().claimedBy(but)) {
            sum = sum.add(c.scale(1 / 3.0));
            n += 1 / 3.0;
        }
        return n == 0 ? Vec3.ZERO : sum.scale(1.0 / n);
    }

    /** How wide a field of fire she has from {@code eye} about the way to {@code aim}: the share of five ways open 16 blocks. */
    private static double field(Level level, Vec3 eye, Vec3 aim) {
        float yaw = Formation.yaw(new Vec3(aim.x - eye.x, 0, aim.z - eye.z).normalize());
        int open = 0;
        for (float turn : new float[] {-60, -30, 0, 30, 60}) if (Terrain.clear(level, eye, Formation.travel(yaw + turn), 16) >= 16) open++;
        return open / 5.0;
    }

    /** Whether one of the cells beside {@code pos} hides one crouching there from eyes at {@code eye}. */
    private static boolean coverBeside(Level level, BlockPos pos, Vec3 eye) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos cell = pos.relative(d);
            if (cheapStand(level, cell) && blocked(level, eye, Vec3.atBottomCenterOf(cell).add(0, HEAD_CROUCH, 0))) return true;
        }
        return false;
    }

    /** Whether the point is on the line another fires along. */
    private static boolean crosses(Vec3 feet, List<Vec3[]> lines) {
        for (Vec3[] l : lines) {
            if (feet.distanceTo(l[0]) > 1.5 && PositionScore.onLine(feet, l[0], l[1], PositionScore.IN_LINE)) return true;
        }
        return false;
    }

    /** Whether firing from {@code eye} at {@code aim} would go past one of {@code others}. */
    private static boolean passes(Vec3 eye, Vec3 aim, List<Vec3> others) {
        for (Vec3 o : others) if (PositionScore.onLine(o, eye, aim, PositionScore.IN_LINE)) return true;
        return false;
    }

    /** Whether one could stand at {@code pos}, as the blocks have it: ground under it, feet and head free (cheap; the paths' own check comes last). */
    static boolean cheapStand(Level level, BlockPos pos) {
        BlockPos below = pos.below();
        return !level.getBlockState(below).getCollisionShape(level, below).isEmpty() && Terrain.passable(level, pos) && !Terrain.wet(level, below, level.getBlockState(below));
    }

    /** Whether there is something solid beside {@code pos}, at the feet or the head: cover, or a wall to lean out from. */
    private static boolean walled(Level level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (Terrain.solid(level, pos.relative(d)) || Terrain.solid(level, pos.relative(d).above())) return true;
        return false;
    }

    /** Whether {@code pos} is at an edge: beside it a drop. */
    private static boolean edge(Level level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos cell = pos.relative(d);
            if (Terrain.passable(level, cell) && !Terrain.solid(level, cell.below())) return true;
        }
        return false;
    }

    static boolean blocked(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS;
    }

    static boolean clear(Level level, Vec3 from, Vec3 to) {
        return !blocked(level, from, to);
    }

    /** {@code at} brought within {@code leash} of {@code centre}, level with the ground. */
    static Vec3 clampFlat(Vec3 at, Vec3 centre, double leash) {
        double dx = at.x - centre.x, dz = at.z - centre.z, d = Math.hypot(dx, dz);
        if (d <= leash) return at;
        return new Vec3(centre.x + dx / d * leash, at.y, centre.z + dz / d * leash);
    }
}
