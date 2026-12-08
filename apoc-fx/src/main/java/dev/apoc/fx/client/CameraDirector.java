package dev.apoc.fx.client;

import dev.apoc.fx.CameraShot;
import dev.apoc.fx.Envelope;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Where the camera is while a shot plays. Each frame the view sits between the player's own view of that frame and the
 * shot's spot, by the shot's weight: at 0 it is exactly the vanilla view, so the way out and the way back join without
 * a jump. A shot that arrives while another plays starts from the view of that moment; a shot stopped early (or the
 * player dying) heads back from wherever the camera was.
 */
public final class CameraDirector {
    /** A camera pose: where it is and which way it looks, in degrees as Minecraft counts them. */
    public record Pose(Vec3 pos, float yaw, float pitch) {
        static Pose looking(Vec3 from, Vec3 at) {
            Vec3 d = at.subtract(from);
            double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
            float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90;
            float pitch = (float) -(Mth.atan2(d.y, horizontal) * Mth.RAD_TO_DEG);
            return new Pose(from, yaw, pitch);
        }

        static Pose lerp(Pose a, Pose b, float w) {
            return new Pose(a.pos.lerp(b.pos, w), Mth.rotLerp(w, a.yaw, b.yaw), Mth.lerp(w, a.pitch, b.pitch));
        }
    }

    /** Beyond this distance from the player's eyes the camera counts as away: third person, no hand. */
    public static final double AWAY = 0.6;
    /** The shortest way back when a shot is cut short. */
    private static final int MIN_RETURN = 8;

    private static @Nullable Timed<CameraShot> shot;
    /** The view a shot took over from, when it interrupted another. */
    private static @Nullable Pose handoff;
    /** Heading back early: from this pose to the player's view, over the envelope's out. */
    private static @Nullable Timed<Pose> returning;
    /** The flags of the shot that is playing or being left. */
    private static int flags;
    /** The pose used last frame, or null if the view was the player's own. */
    private static @Nullable Pose last;
    private static @Nullable Vec3 lastSpot, lastTarget;

    private CameraDirector() {}

    static void play(CameraShot s) {
        handoff = last;
        returning = null;
        shot = Timed.now(s, s.timing());
        flags = s.flags();
        lastSpot = null;
        lastTarget = null;
    }

    /** Sends the camera back now, from wherever it is. */
    static void stop() {
        if (shot == null) return;
        int out = Math.max(MIN_RETURN, shot.effect().timing().out());
        shot = null;
        returning = last == null ? null : Timed.now(last, new Envelope(0, 0, out));
    }

    static void reset() {
        shot = null;
        returning = null;
        handoff = null;
        last = null;
        flags = 0;
    }

    public static boolean active() {
        return shot != null || returning != null;
    }

    public static boolean has(int flag) {
        return active() && (flags & flag) != 0;
    }

    /** How far into the shot the picture is, 0–1: letterbox and grade follow it. */
    public static float weight() {
        if (shot != null) return shot.weight();
        if (returning != null) return returning.weight();
        return 0;
    }

    /**
     * The pose for this frame, given the player's own view, or null to leave the vanilla view alone. Called once per
     * frame from the camera setup.
     */
    public static @Nullable Pose pose(Level level, Pose player, float partialTick) {
        if (shot != null) {
            CameraShot s = shot.effect();
            Envelope e = s.timing();
            float t = shot.age();
            if (t >= e.duration()) {
                shot = null;
                handoff = null;
                return last = null;
            }
            Vec3 spot = s.from().resolve(level, partialTick);
            Vec3 target = s.lookAt().resolve(level, partialTick);
            if (spot != null) lastSpot = spot;
            if (target != null) lastTarget = target;
            if (lastSpot == null || lastTarget == null) {
                // The entity it follows was never there: nothing to look at.
                stop();
                return last = null;
            }
            Pose base = t < e.in() && handoff != null ? handoff : player;
            return last = Pose.lerp(base, Pose.looking(lastSpot, lastTarget), e.weight(t));
        }
        if (returning != null) {
            if (returning.finished()) {
                returning = null;
                flags = 0;
                return last = null;
            }
            return last = Pose.lerp(player, returning.effect(), returning.weight());
        }
        return last = null;
    }

    /** Whether the camera is far enough from the player's eyes to show them from outside. */
    public static boolean away(Pose pose, Vec3 eyes) {
        return pose.pos.distanceToSqr(eyes) > AWAY * AWAY;
    }
}
