package dev.apoc.meme.client;

/** Hold for about 30 ms, with at least one rendered frame down between successive snaps. */
final class ShotPose {
    private int seen;
    private float until = -1;
    private boolean up;

    boolean raised(int shots, float now) {
        if (shots != seen) {
            // Low frame rates can deliver another shot before the down pose has been seen.
            if (up) {
                up = false;
                until = -1;
                return false;
            }
            seen = shots;
            until = now + .6f;
        }
        up = now < until;
        return up;
    }
}
