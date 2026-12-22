package dev.apoc.anomaly.field;

import javax.annotation.Nullable;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What flies fast in a {@link SlowBubble}: an arrow, a bullet of any mod's. One of its ticks may take it from one side of a
 * bubble to the other, so it ticks each time as ever but is given only a share of its speed to do it with, and has its own
 * back after, less what so small a share of a tick costs it. So it goes by small steps, hits what is in its way as it comes
 * to it, hits as hard as ever, and is out again with the speed and the way it had. One that comes from outside is stopped
 * at the edge first.
 */
final class SlowShot {
    /** So far inside the edge one that comes from outside is stopped, in blocks. */
    private static final double INSIDE = 0.05;
    /** Under this share of its speed left after a tick, it was not the air that took the rest: it bounced. */
    private static final double BOUNCED = 0.3;

    /** Its speed as it is outside, while it ticks with less. */
    private @Nullable Vec3 own;
    private Vec3 given = Vec3.ZERO;
    private float share, lived;
    private boolean struck;

    /**
     * Before a tick of {@code p}: whether it is one of these now. Not one that is no faster than {@code fastest} in a
     * bubble, which may as well tick less often.
     */
    static boolean before(Projectile p) {
        Vec3 v = p.getDeltaMovement();
        double speed = v.length();
        AnomalyEntity in = null;
        double way = speed;
        if (speed > 1.0e-3) for (AnomalyEntity one : About.in(p.level())) {
            if (!one.awake() || !(one.kind().behaviour() instanceof SlowBubble)) continue;
            double at = meets(one, p.position(), v, way);
            if (at < 0) continue;
            in = one;
            way = at;
            if (at == 0) break;
        }
        float share = in == null ? 1 : way > 0 ? (float) ((way + INSIDE) / speed) : ((SlowBubble) in.kind().behaviour()).share(speed);
        if (in == null || way > 0 && share >= 1 || way == 0 && speed <= ((SlowBubble) in.kind().behaviour()).fastest()) {
            if (p.hasData(Held.SHOT)) p.removeData(Held.SHOT);
            // One that is on its way in, and has some way to go, is nobody's yet; one that is in and slow is the bubble's.
            return in != null && way > 0;
        }
        SlowShot shot = p.getData(Held.SHOT);
        shot.own = v;
        shot.given = v.scale(share);
        shot.share = share;
        shot.struck = false;
        p.setDeltaMovement(shot.given);
        return true;
    }

    /** How far along {@code way} from {@code from} the edge of {@code one} is, in blocks: 0 in it, less than 0 if not within {@code most}. */
    private static double meets(AnomalyEntity one, Vec3 from, Vec3 way, double most) {
        if (!one.bounds().inflate(INSIDE).intersects(new AABB(from, from.add(way)).inflate(INSIDE))) return -1;
        Vec3 on = way.normalize();
        for (double at = 0; at <= most; ) {
            double off = one.outside(from.add(on.scale(at)));
            if (off < 1.0e-3) return at;
            at += Math.max(off, INSIDE);
        }
        return -1;
    }

    /** It has hit something: with all its speed, which is what many a projectile's damage goes by. */
    void strikes(Projectile p) {
        if (own == null) return;
        struck = true;
        // On a client nothing comes of it but that it leaps on until the server takes it away.
        if (!p.level().isClientSide) p.setDeltaMovement(own);
    }

    void after(Projectile p) {
        if (own == null) return;
        if (!struck) p.setDeltaMovement(after(own, given, p.getDeltaMovement(), share, p.getGravity()));
        own = null;
        // Nor is it older by more than it has lived: bullets go by that.
        lived += share;
        if (lived >= 1) lived--;
        else if (p.tickCount > 1) p.tickCount--;
    }

    /**
     * Its speed after {@code share} of a tick. What a whole one does to it is seen by what one has just made of {@code
     * given}: it kept a part of that against the air, and lost some of its height, whatever its speed, to its weight.
     *
     * @param weight what it says its weight is, for one that goes straight up or down, where the two are not to be told apart
     */
    static Vec3 after(Vec3 own, Vec3 given, Vec3 now, float share, double weight) {
        double flat = given.horizontalDistanceSqr();
        double kept = flat > 1.0e-6 ? (now.x * given.x + now.z * given.z) / flat : (now.y + weight) / given.y;
        if (kept < BOUNCED) return now.scale(1 / share);
        kept = Math.min(kept, 1);
        double fell = now.y - given.y * kept;
        return own.scale(1 - (1 - kept) * share).add(0, fell * share, 0);
    }
}
