package dev.apoc.companion.brain;

import java.util.ArrayDeque;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What the brain keeps of a squad player with companions, read each round: the way he goes (smoothed, so that looking
 * about does not swing the formation), how fast, since when he has stood still; whether he sneaks, sprints or aims; his
 * gun; the ground about him; when he last fired and at whom. On the server.
 */
public final class Leader {
    /** How far he must have gone in a round to be moving (blocks in {@link SquadBrain#EVERY} ticks). */
    static final double MOVED = 0.25;
    /** How far the way he goes turns in a round, at most (degrees): about turning takes four rounds. */
    static final float TURN_MOST = 50;
    /** How often the ground about him is read again (ticks), and after how far he has gone (blocks). */
    static final int GROUND_EVERY = 20;
    static final double GROUND_AFTER = 3;
    /**
     * How much wider the other side must be (blocks seen, {@link Terrain#wider}) before the wide flank changes sides: else
     * any tree or wall coming into sight across the field sent her round him to the other side and back.
     */
    static final double SIDE_CHANGE = 8;
    /** Faster than this over a round (blocks a tick) he is on the move, not shuffling about where he stands. */
    static final double ON_THE_MOVE = 0.05;
    /** His look turned less than this (degrees) for this long (ticks) rests where it is. */
    static final double LOOK_STILL = 12;
    static final int LOOK_RESTS = 40;

    final UUID id;
    private @Nullable Vec3 last;
    private final ArrayDeque<Vec3> trail = new ArrayDeque<>();
    private @Nullable ResourceKey<Level> dimension;

    /**
     * The newest point of his trail near a stranded follower at {@code from} that is clearly nearer to him and that she can
     * stand at or beside ({@code footing}): where he swam, sailed or was in the air there is none. Null without one.
     */
    public @Nullable Vec3 waypoint(Vec3 from, Predicate<Vec3> footing) {
        if (last == null) return null;
        double gap = from.distanceTo(last) - 3;
        for (Vec3 p : trail) {
            double d = p.distanceToSqr(from);
            if (d >= 4 && d <= 12 * 12 && p.distanceTo(last) < gap && footing.test(p)) return p;
        }
        return null;
    }

    private long lastAt;
    /** The way he goes: horizontal, length 1. */
    Vec3 travel;
    /** How fast he goes (blocks a tick, smoothed); how fast he went over the last round. */
    double pace, speed;
    /** Which way he went over the last round (horizontal, length 1; nothing if he did not move): not smoothed, unlike {@link #travel}. */
    Vec3 going = Vec3.ZERO;
    /** When he last moved (game time). */
    long movedAt;
    boolean sneaking, sprinting, aiming;
    /** Where he looked when his look last moved on, and since when (game time). */
    private @Nullable Vec3 look;
    private long lookSince;
    WeaponClass weapon = WeaponClass.NONE;
    Formation.Ground ground = Formation.Ground.OPEN;
    boolean wideOnRight = true;
    private @Nullable Vec3 groundAt;
    private long groundTime = Long.MIN_VALUE / 2;
    /** When he last fired (game time), and at whom he last fired or hit, and when. */
    long firedAt = Long.MIN_VALUE / 2;
    @Nullable UUID target;
    long targetAt = Long.MIN_VALUE / 2;
    /** Until when his companions may fire on his lead (the rule of engagement 跟我开火): he fired, or the squad was seen or hit. */
    long releasedUntil = Long.MIN_VALUE / 2;
    /** How long he has been halted at each stage, and the halt as of the last round. */
    Halt halt = Halt.MOVING;
    /** Which of his companions keeps watch while the others rest, and until when; when one of them last chatted. */
    int sentry;
    long sentryUntil;
    long chatAt;

    Leader(ServerPlayer player, long now) {
        this.id = player.getUUID();
        this.travel = Formation.travel(player.getYRot());
        this.movedAt = now;
        this.lastAt = now;
    }

    /** Reads him as he is now. */
    void sample(ServerPlayer player, long now) {
        Vec3 at = player.position();
        sneaking = player.isShiftKeyDown() || player.isCrouching();
        sprinting = player.isSprinting();
        aiming = Aiming.aiming(player);
        Vec3 looks = player.getLookAngle();
        if (look == null || looks.dot(look) < Math.cos(Math.toRadians(LOOK_STILL))) {
            look = looks;
            lookSince = now;
        }
        weapon = Weapons.of(player.getMainHandItem());
        if (dimension != player.level().dimension() || last == null || at.distanceTo(last) > 24) {
            dimension = player.level().dimension();
            trail.clear();
            groundAt = null;
            pace = 0;
            // Just met, or come from far off at once: as he faces.
            last = at;
            lastAt = now;
            travel = Formation.travel(player.getYRot());
            movedAt = now;
            speed = 0;
            going = Vec3.ZERO;
        } else if (now > lastAt) {
            Vec3 step = new Vec3(at.x - last.x, 0, at.z - last.z);
            double moved = step.length();
            speed = moved / (now - lastAt);
            pace = pace * 0.5 + speed * 0.5;
            going = moved > 1e-4 ? step.scale(1 / moved) : Vec3.ZERO;
            if (moved > MOVED * (now - lastAt) / SquadBrain.EVERY) {
                movedAt = now;
                // Turned toward the way he went, at most so far a round: looking about, or a step aside, does not swing it.
                float was = Formation.yaw(travel), to = Formation.yaw(step.normalize());
                travel = Formation.travel(was + net.minecraft.util.Mth.clamp(Formation.wrap(to - was), -TURN_MOST, TURN_MOST));
            }
            last = at;
            lastAt = now;
        }
        if (trail.isEmpty() || at.distanceToSqr(trail.getFirst()) >= 1) {
            trail.addFirst(at);
            if (trail.size() > 48) trail.removeLast();
        }
        if (groundAt == null || now - groundTime >= GROUND_EVERY || at.distanceTo(groundAt) > GROUND_AFTER) {
            ground = Terrain.ground(player.level(), at, travel, groundAt == null ? null : ground);
            double wider = Terrain.wider(player.level(), at, travel);
            if (groundAt == null) wideOnRight = wider >= 0;
            else if (wideOnRight ? wider < -SIDE_CHANGE : wider > SIDE_CHANGE) wideOnRight = !wideOnRight;
            groundAt = at;
            groundTime = now;
        }
    }

    /** For how long he has stood still (ticks). */
    long still(long now) {
        return now - movedAt;
    }

    /** Whether he is on the move: he went faster than {@link #ON_THE_MOVE} over the last round. */
    public boolean onTheMove() {
        return speed > ON_THE_MOVE;
    }

    /** Where he was at the last round (the brain's places about him were laid from there); null before he is read. */
    public @Nullable Vec3 at() {
        return last;
    }

    /** Which way he went over the last round (horizontal, length 1; zero if he did not move). */
    public Vec3 going() {
        return going;
    }

    /** How fast he went over the last round (blocks a tick): his speed now, not smoothed. */
    public double speed() {
        return speed;
    }

    /** Whether {@code player}'s look (he is this one) has rested where it is for {@link #LOOK_RESTS} ticks: not looking about. */
    public boolean lookRests(Player player, long now) {
        return look != null && now - lookSince >= LOOK_RESTS && player.getLookAngle().dot(look) >= Math.cos(Math.toRadians(LOOK_STILL));
    }

    /**
     * Whether {@code player}'s line of fire (he is this one) is one to keep out of now (the squad AI plan, 五: 不挡枪线): he
     * aims; or he has something to shoot with in hand and walks with it, or his look rests on where it is. Not while he
     * only looks about where he stands.
     */
    public boolean lineOfFire(Player player, long now) {
        if (Aiming.aiming(player)) return true;
        return Aiming.armed(player) && (onTheMove() || lookRests(player, now));
    }

    /** How he goes, for the formation: regrouping, sprinting, aiming as he walks slowly, or as ever. */
    Formation.Pace pace(boolean regroup) {
        if (regroup) return Formation.Pace.REGROUP;
        if (sprinting) return Formation.Pace.SPRINTING;
        if (aiming && pace < 0.18) return Formation.Pace.AIMING;
        return Formation.Pace.NORMAL;
    }

    /** He fired (or hit someone), at {@code at} if known. */
    void fired(long now, @Nullable UUID at) {
        firedAt = now;
        if (at != null) {
            target = at;
            targetAt = now;
        }
    }

    public Vec3 travel() {
        return travel;
    }

    public Formation.Ground ground() {
        return ground;
    }

    /** Whether the wide flank of his formation is on his right. */
    public boolean wideOnRight() {
        return wideOnRight;
    }

    public boolean sneaking() {
        return sneaking;
    }

    public boolean sprinting() {
        return sprinting;
    }

    public boolean aiming() {
        return aiming;
    }

    public double paceNow() {
        return pace;
    }

    public Halt halt() {
        return halt;
    }

    /** Whom he last fired at or hit, if within {@code ticks}; null for none. */
    public @Nullable UUID target(long now, long ticks) {
        return target != null && now - targetAt <= ticks ? target : null;
    }
}
