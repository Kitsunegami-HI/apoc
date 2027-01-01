package dev.apoc.ark.boat;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** How one entity is aboard a boat, or was: hung on it by a mixin once it has come near one ({@link Carrying} does the rest). */
public final class Aboard {
    /** Every entity. */
    public interface Holder {
        @Nullable
        Aboard apoc_ark$aboard();

        void apoc_ark$aboard(Aboard aboard);
    }

    /** What it goes with. */
    @Nullable
    Deck boat;
    static final int NEVER = -9;
    /** By that boat's clock, when it was last said to hold her ({@link Carrying#hold}). */
    int saidAt = NEVER;

    // ---- Within Entity#move: the boat under its feet, the one whose walls are in its way, along which of its axes, and the speed it had.
    @Nullable
    Deck support, wall;
    boolean blockedX, blockedZ, hullOnly;
    Vec3 speed = Vec3.ZERO, held = Vec3.ZERO;

    // ---- A player's, on the server, by what their client says.
    /** Where they are on the boat and which way they face there; where that was in the world when their client had them there. */
    Vec3 local = Vec3.ZERO, seenAt = Vec3.ZERO;
    float yaw;
    /** How many ticks behind the server's boat their client sees it. */
    double lag;
    /** Where they were as this tick began, and how often they have spoken since. */
    Vec3 first = Vec3.ZERO;
    int steps;
    double stride;
    /** The last correction sent (server) or got (client), and the ticks since while it is unanswered; -1 once it is. What was said before the answer does not count. */
    int fix, unanswered = -1;
    /** The boat they were on when they logged out, for so many more ticks: it may not be loaded yet. */
    @Nullable
    UUID left;
    int waits;

    // ---- On a client. The player's own: where they were on the boat as the tick began, and how far it turned them, taken back between ticks.
    Vec3 from = Vec3.ZERO;
    BoatPose was;
    float turned;
    boolean carried, drawn;
    // Others: the boat they were told to be on, where, and in how many ticks to be there.
    int told = -1, inTicks;
    Vec3 target = Vec3.ZERO, shown = Vec3.ZERO;
    float targetYaw, targetHead, targetPitch, head, fromYaw, fromHead;
    boolean onGround;
    /** As they came aboard or left: how far they were seen from where they then were said to be, easing away over so many more ticks. */
    Vec3 slip = Vec3.ZERO;
    int slips, slipsOf;

    /** The last correction there was: what a client says from there on carries its number. */
    public int fix() {
        return fix;
    }

    public static @Nullable Aboard of(Entity e) {
        return ((Holder) e).apoc_ark$aboard();
    }

    /** Whether it holds its boat, in this tick or, until that is over for it, the last: it hangs on her side, or climbs over that. */
    boolean holds() {
        return boat != null && saidAt >= boat.clock - 1;
    }

    static Aboard make(Entity e) {
        Aboard aboard = of(e);
        if (aboard == null) ((Holder) e).apoc_ark$aboard(aboard = new Aboard());
        return aboard;
    }

    /** What {@code e} goes with: it stands on it, sits in it or holds it; null if it does none of these. */
    public static @Nullable Deck deck(Entity e) {
        if (e.getVehicle() instanceof Deck.Seat seat) return seat.deck();
        Aboard aboard = of(e);
        return aboard == null ? null : aboard.boat;
    }

    /** That, if it is a boat. */
    public static @Nullable CabinBoat boat(Entity e) {
        return deck(e) instanceof CabinBoat boat ? boat : null;
    }
}
