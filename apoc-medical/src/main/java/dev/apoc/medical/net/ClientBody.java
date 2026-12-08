package dev.apoc.medical.net;

import javax.annotation.Nullable;

/**
 * The local player's own {@link BodyState}, as the server last sent it. Filled on the client only; holds no client
 * classes, so the packet handler can name it on either side. Null until the first state arrives (or with a server
 * without apoc-medical), when nothing is held back.
 */
public final class ClientBody {
    private static volatile @Nullable BodyState state;

    private ClientBody() {}

    public static @Nullable BodyState get() {
        return state;
    }

    static void set(@Nullable BodyState state) {
        ClientBody.state = state;
    }

    /** Forgets the state (leaving a world). */
    public static void clear() {
        state = null;
    }

    /** Whether the body lets the local player sprint. */
    public static boolean canSprint() {
        BodyState s = state;
        return s == null || s.canSprint();
    }
}
