package dev.apoc.ark.ferry;

import dev.apoc.ark.travel.Companions;
import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.CameraShots;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFx;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * What those a ferry fetches see as it leaves: they sit on its benches, their companions with them, its doors shutting, and the camera goes up with
 * it, looking down past it at the pad, until the screen goes white.
 */
final class FerryAscent {
    /** The white: ticks until it is full, full, and until it is gone. */
    private static final int WHITE_IN = 15, WHITE_HOLD = 20, WHITE_OUT = 20;
    /** In ticks after they sit: the white; and when it is full, and they are no longer needed there. */
    static final int WHITE = 80, OVER = WHITE + WHITE_IN;

    /** Where the camera goes with the ferry, and what it looks at, from its middle in blocks: to its left, up, towards its nose. */
    private static final Vec3 SPOT = new Vec3(5, 7.5, -5.5), LOOKS = new Vec3(0, -1.8, 0.3);

    private FerryAscent() {}

    /** It is about to leave, with {@code passengers} in it. */
    static void start(Ferry ferry, List<ServerPlayer> passengers) {
        CameraShot shot = CameraShot.of(CameraPoint.on(ferry, SPOT), CameraPoint.on(ferry, LOOKS)).timing(0, OVER + WHITE_HOLD, 0).letterbox().cinema();
        FerrySeat.all(ferry, Companions.withThem(passengers));
        for (ServerPlayer passenger : passengers) {
            // An open screen would hide it all.
            passenger.closeContainer();
            CameraShots.play(passenger, shot);
        }
    }

    /** Black for whom a story ends here ({@link Homecoming}). */
    static void white(List<ServerPlayer> passengers) {
        passengers.forEach(p -> ScreenFx.cover(p, Homecoming.due(p) ? ScreenCover.black(WHITE_IN, WHITE_HOLD, WHITE_OUT) : ScreenCover.white(WHITE_IN, WHITE_HOLD, WHITE_OUT)));
    }
}
