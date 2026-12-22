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
 * What the passengers see as the ferry takes them off: the screen goes black, and they sit on its benches, its doors
 * shutting; the camera goes along the left bench's faces from the stern to the bow, where it turns round to them all;
 * then it stands outside and watches the ferry lift off and fly away, until the screen goes white. Everyone else sees them sit there and fly off.
 * Their companions sit with them ({@link Companions#withThem}).
 */
final class FerryTakeOff {
    /** The black: ticks until it is full, full, and until it is gone. */
    private static final int BLACK_IN = 8, BLACK_HOLD = 4, BLACK_OUT = 10;
    /** The way along the faces starts this many ticks after the cut to it, and takes so many. */
    private static final int WAIT = 4, ALONG = 66;
    /** The white: ticks until it is full, full, and until it is gone. */
    private static final int WHITE_IN = 15, WHITE_HOLD = 20, WHITE_OUT = 20;
    /** When, in ticks after the countdown: everyone sits; the cut to outside, just before it lifts off; the white. */
    static final int SITS = BLACK_IN;
    private static final int OUTSIDE = SITS + WAIT + ALONG + 2, WHITE = OUTSIDE + 62;
    /** When it lifts off, and when its passengers are set down. */
    static final int LIFTS_OFF = OUTSIDE + 4, OVER = WHITE + WHITE_IN;

    /** The way along the faces, from the middle of the pad in blocks: to the ferry's left, up, towards its nose. */
    private static final Vec3 STERN = new Vec3(-0.25, 2.5, -2.6), STERN_LOOKS = new Vec3(1.1, 2.25, -0.6);
    private static final Vec3 BOW = new Vec3(0, 2.55, 1.7), BOW_LOOKS = new Vec3(0.25, 2.1, -1.2);
    /** Where the camera stands outside, and what it watches: the ferry, over its middle. */
    private static final Vec3 DECK = new Vec3(-6, 1.5, -9), WATCHES = new Vec3(0, 2, 0);

    private FerryTakeOff() {}

    /** One tick of it, the {@code tick}th after the countdown. */
    static void tick(Ferry ferry, List<ServerPlayer> passengers, int tick) {
        if (tick == 0) {
            passengers.forEach(p -> ScreenFx.cover(p, ScreenCover.black(BLACK_IN, BLACK_HOLD, BLACK_OUT)));
        } else if (tick == SITS) {
            FerrySeat.all(ferry, Companions.withThem(passengers));
            // An open screen would hide it all.
            passengers.forEach(ServerPlayer::closeContainer);
            play(passengers, aboard(ferry, STERN, STERN_LOOKS).timing(0, 2 * WAIT, 0));
        } else if (tick == SITS + WAIT) {
            play(passengers, aboard(ferry, BOW, BOW_LOOKS).timing(ALONG, 20, 0));
        } else if (tick == OUTSIDE) {
            Vec3 middle = ferry.position().add(WATCHES), deck = ferry.position().add(DECK.yRot(-ferry.getYRot() * (float) (Math.PI / 180)));
            play(passengers, CameraShot.of(CameraPoint.world(CameraShots.reach(ferry.level(), middle, deck)), CameraPoint.on(ferry, WATCHES)).timing(0, OVER - OUTSIDE + 20, 0));
        } else if (tick == WHITE) {
            passengers.forEach(p -> ScreenFx.cover(p, ScreenCover.white(WHITE_IN, WHITE_HOLD, WHITE_OUT)));
        }
    }

    private static CameraShot aboard(Ferry ferry, Vec3 from, Vec3 at) {
        return CameraShot.of(CameraPoint.on(ferry, from), CameraPoint.on(ferry, at));
    }

    private static void play(List<ServerPlayer> passengers, CameraShot shot) {
        passengers.forEach(p -> CameraShots.play(p, shot.letterbox().cinema()));
    }
}
