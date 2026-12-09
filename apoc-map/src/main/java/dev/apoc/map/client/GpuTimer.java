package dev.apoc.map.client;

import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/**
 * GPU time of a stretch of work, measured with timer queries and read a few frames later so it never stalls. Only for
 * measuring in the development scenes: timer queries do not nest, and another one running at the same time would clash.
 */
final class GpuTimer {
    private static final int SLOTS = 4;
    private final int[] ids = new int[SLOTS];
    private final boolean[] waiting = new boolean[SLOTS];
    private int next;
    private long lastNanos = -1;

    void begin() {
        if (ids[0] == 0) GL15.glGenQueries(ids);
        poll();
        if (waiting[next]) return;
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, ids[next]);
    }

    void end() {
        if (waiting[next]) return;
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
        waiting[next] = true;
        next = (next + 1) % SLOTS;
    }

    private void poll() {
        for (int i = 0; i < SLOTS; i++) {
            if (waiting[i] && GL15.glGetQueryObjecti(ids[i], GL15.GL_QUERY_RESULT_AVAILABLE) != 0) {
                lastNanos = GL33.glGetQueryObjecti64(ids[i], GL15.GL_QUERY_RESULT);
                waiting[i] = false;
            }
        }
    }

    long lastNanos() {
        return lastNanos;
    }
}
