package dev.apoc.companion.body;

/** One crosshair per shooter, independent of pathfinding, policy steps and target switches. Angles in degrees. */
final class AimTracker {
    private static final long NEVER = Long.MIN_VALUE / 2;
    private double yaw, pitch, turn, tilt, error = 180, climb;
    private long lastSeen = NEVER, ready, lastShot = NEVER, cooled = NEVER;
    private int tracked = -1;

    void reset() {
        lastSeen = NEVER;
        tracked = -1;
        error = 180;
    }

    static int reaction(double angle, boolean reacquire, float sample) {
        if (reacquire) return 2 + (int) (3 * sample);
        if (angle <= 12) return 3 + (int) (3 * sample);
        if (angle <= 60) return 5 + (int) (4 * sample);
        if (angle <= 120) return 7 + (int) (5 * sample);
        return 9 + (int) (6 * sample);
    }

    boolean acquiring(int id, long tick) {
        return tracked != id || tick - lastSeen > 1;
    }

    boolean track(long tick, int id, double facing, double looking, double wantYaw, double wantPitch, float sample) {
        return track(tick, id, facing, looking, wantYaw, wantPitch, sample, 1);
    }

    /** @param reacts her time to react, times this */
    boolean track(long tick, int id, double facing, double looking, double wantYaw, double wantPitch, float sample, double reacts) {
        if (acquiring(id, tick)) {
            if (tick - lastSeen > 1) {
                yaw = facing;
                pitch = looking;
                turn = tilt = 0;
            }
            double angle = Math.hypot(wrap(wantYaw - yaw), wantPitch - pitch);
            ready = tick + Math.round(reaction(angle, tracked == id && tick - lastSeen <= 30, sample) * reacts);
            tracked = id;
        }
        lastSeen = tick;
        double dx = wrap(wantYaw - yaw), dy = wantPitch - pitch;
        turn = approach(turn, dx * 0.62, 7, 22);
        tilt = approach(tilt, dy * 0.62, 5, 14);
        yaw = wrap(yaw + turn);
        pitch = Math.clamp(pitch + tilt, -90, 90);
        error = Math.hypot(wrap(wantYaw - yaw), wantPitch - pitch);
        return tick >= ready;
    }

    private static double approach(double speed, double wanted, double acceleration, double limit) {
        return Math.clamp(speed + Math.clamp(wanted - speed, -acceleration, acceleration), -limit, limit);
    }

    private static double wrap(double degrees) {
        return degrees - 360 * Math.floor((degrees + 180) / 360);
    }

    void cool(long tick) {
        // Allow normal weapon cycling. Release the trigger for longer and the sight settles.
        long start = Math.max(cooled, lastShot + 3);
        if (tick > start) climb = Math.max(0, climb - 0.095 * (tick - start));
        cooled = tick;
    }

    void shot(long tick, double profileClimb) {
        lastShot = tick;
        climb = Math.min(1.2, climb + (climb < 0.6 ? 0.07 : 0.04) * (profileClimb / 0.12));
    }

    long sinceShot(long tick) { return tick - lastShot; }
    double multiplier() { return 1 + climb; }
    double error() { return error; }
    double yaw() { return yaw; }
    double pitch() { return pitch; }
    boolean ready(long tick) { return tick - lastSeen <= 1 && tick >= ready; }
}
