package dev.apoc.ark.boat;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What a client has of boats and of who is aboard. The player's own is moved here and tells the server; all others are where
 * on the boat the server says, on the boat as it is drawn here.
 *
 * <p>Those who come aboard or leave pass between two times: aboard one is seen with the boat, a little late; ashore, or in the
 * water, where one is by now. Between the two lie as many blocks as the boat went meanwhile, which they ease over.
 */
public final class Shown {
    /** Ticks vanilla takes to have somebody where it is told they are. */
    private static final int IN_TICKS = 3;
    /** Ticks to ease over each block they were seen off as they came aboard or left; the most ticks for that, and the most blocks. */
    private static final int SLIPS = 12, LONGEST = 40;
    private static final double FARTHEST = 16;
    /** The last correction, if its boat is not here yet. */
    private static @Nullable BoatPayloads.Fix waiting;
    /** The last correction got: the player's entity may be a new one since. */
    private static int fix;

    private Shown() {}

    /** Off the server: what it said is of no boat on the next. */
    public static void forget() {
        waiting = null;
        fix = 0;
    }

    static void at(Level level, BoatPayloads.At at) {
        if (level.getEntity(at.boat()) instanceof CabinBoat boat) boat.track.mark(at.tick(), at.pose());
    }

    /** Before anything moves in a client's tick: the boats are where they will be drawn at its end. */
    public static void tick(Player player) {
        for (CabinBoat boat : CabinBoat.in(player.level())) boat.follow();
        if (waiting != null) fixed(player, waiting);
    }

    // ---- Before and after the tick of whoever is aboard. What is drawn between two ticks goes from the one place on the boat to the other.

    /** Goes with the boat. By how many degrees that turned the player's own view, if it is them. */
    public static float before(Entity e) {
        Aboard b = Aboard.of(e);
        if (b == null) return 0;
        b.carried = b.drawn = false;
        b.turned = 0;
        if (e.isPassenger()) {
            if (Carrying.ours(e)) Carrying.forget(b);
            b.slips = 0;
            return 0;
        }
        if (!Carrying.ours(e)) {
            if (b.told >= 0) follow(e, b);
            else if (b.slips > 0) shift(e, b.slip.scale(-eased(b)));
            return 0;
        }
        if (b.boat != null && b.boat.isRemoved()) Carrying.leave(e, b);
        if (b.boat == null) return 0;
        BoatPose was = b.boat.prev, now = b.boat.now;
        b.was = was;
        b.from = was.in(e.position());
        Carrying.go(e, now.out(b.from));
        old(e, e.position());
        b.turned = (float) (now.yaw() - was.yaw());
        turn(e, b.turned);
        e.setDeltaMovement(now.turnOut(was.turnIn(e.getDeltaMovement())));
        b.carried = true;
        return b.turned;
    }

    /** Where it was before the tick is on the boat as that was. By how many degrees the player's own view is drawn from, if it is them. */
    public static float after(Entity e) {
        Aboard b = Aboard.of(e);
        if (b == null) return 0;
        if (!b.carried) {
            if (b.slips > 0 && b.told < 0 && !Carrying.ours(e)) {
                Vec3 was = b.slip.scale(eased(b));
                b.slips--;
                Vec3 now = b.slip.scale(eased(b));
                // Told only how they turn, vanilla takes it that they stay where they are: that has to be where they are, not where they are seen.
                if (e.lerpTargetX() == e.getX() && e.lerpTargetY() == e.getY() && e.lerpTargetZ() == e.getZ()) e.lerpTo(e.getX(), e.getY(), e.getZ(), e.getYRot(), e.getXRot(), 1);
                e.setPos(e.position().add(now));
                old(e, new Vec3(e.xo, e.yo, e.zo).add(was));
            }
            return 0;
        }
        b.drawn = true;
        if (Carrying.ours(e)) {
            old(e, b.was.out(b.from));
            e.yRotO -= b.turned;
            if (e instanceof LivingEntity living) {
                living.yBodyRotO -= b.turned;
                living.yHeadRotO -= b.turned;
            }
            return -b.turned;
        }
        if (b.boat == null) return 0;
        BoatPose now = b.boat.now;
        Vec3 at = now.out(b.shown);
        e.setPos(at.x, at.y, at.z);
        old(e, b.was.out(b.from));
        e.yRotO = near((float) b.was.yaw() + b.fromYaw, e.getYRot());
        if (e instanceof LivingEntity living) {
            living.yBodyRotO -= b.turned;
            living.yHeadRotO = near((float) b.was.yaw() + b.fromHead, living.yHeadRot);
        }
        return 0;
    }

    private static void old(Entity e, Vec3 at) {
        e.xo = e.xOld = at.x;
        e.yo = e.yOld = at.y;
        e.zo = e.zOld = at.z;
    }

    private static void shift(Entity e, Vec3 by) {
        e.setPos(e.position().add(by));
        old(e, new Vec3(e.xo, e.yo, e.zo).add(by));
    }

    private static void turn(Entity e, float by) {
        e.setYRot(e.getYRot() + by);
        e.yRotO += by;
        if (!(e instanceof LivingEntity living)) return;
        living.yBodyRot += by;
        living.yBodyRotO += by;
        living.yHeadRot += by;
        living.yHeadRotO += by;
    }

    private static float near(float yaw, float to) {
        return to + Mth.wrapDegrees(yaw - to);
    }

    /** How much of a slip is left: it starts and ends gently. */
    private static double eased(Aboard b) {
        double t = b.slips == 0 ? 0 : (double) b.slips / b.slipsOf;
        return t * t * (3 - 2 * t);
    }

    private static void slips(Entity e, Aboard b, Vec3 off) {
        b.slip = off;
        b.slips = b.slipsOf = e instanceof LivingEntity && off.length() < FARTHEST ? Math.min(LONGEST, Mth.ceil(off.length() * SLIPS)) : 0;
    }

    /** Another's place goes to what the server told, in vanilla's three steps, but on the boat. */
    private static void follow(Entity e, Aboard b) {
        CabinBoat boat = e.level().getEntity(b.told) instanceof CabinBoat it ? it : null;
        b.boat = boat;
        if (boat == null) return;
        b.was = boat.prev;
        b.from = b.shown;
        b.fromYaw = b.yaw;
        b.fromHead = b.head;
        if (b.inTicks > 0) {
            b.local = b.local.add(b.target.subtract(b.local).scale(1.0 / b.inTicks));
            b.yaw += Mth.wrapDegrees(b.targetYaw - b.yaw) / b.inTicks;
            b.head += Mth.wrapDegrees(b.targetHead - b.head) / b.inTicks;
            e.setXRot(e.getXRot() + (b.targetPitch - e.getXRot()) / b.inTicks);
            b.inTicks--;
        }
        if (b.slips > 0) b.slips--;
        b.shown = b.local.add(b.slip.scale(eased(b)));
        Vec3 at = boat.now.out(b.shown);
        e.setPos(at.x, at.y, at.z);
        // Their legs go as fast as they walk there, not as the boat does.
        old(e, boat.now.out(b.from));
        b.turned = (float) (boat.now.yaw() - boat.prev.yaw());
        e.setYRot((float) boat.now.yaw() + b.yaw);
        if (e instanceof LivingEntity living) {
            living.yBodyRot += b.turned;
            living.yHeadRot = (float) boat.now.yaw() + b.head;
        }
        e.setOnGround(true);
        b.carried = true;
    }

    // ---- What the server says.

    static void told(Player player, BoatPayloads.Seen seen) {
        Entity e = player.level().getEntity(seen.entity());
        if (e == null || e == player) return;
        Aboard b = Aboard.make(e);
        if (seen.boat() < 0) {
            slips(e, b, b.boat == null ? Vec3.ZERO : e.position().subtract(seen.at()));
            b.told = -1;
            b.boat = null;
            return;
        }
        boolean comes = b.told != seen.boat();
        b.told = seen.boat();
        b.target = seen.at();
        b.targetYaw = seen.yaw();
        b.targetHead = seen.head();
        b.targetPitch = seen.pitch();
        b.inTicks = IN_TICKS;
        if (!comes) return;
        b.local = b.shown = b.target;
        b.yaw = b.targetYaw;
        b.head = b.targetHead;
        b.slips = 0;
        if (!(player.level().getEntity(b.told) instanceof CabinBoat boat)) return;
        // From where they are seen now.
        slips(e, b, boat.now.in(e.position()).subtract(b.target));
        if (b.slips == 0) return;
        b.shown = b.target.add(b.slip);
        b.yaw = Mth.wrapDegrees((float) (e.getYRot() - boat.now.yaw()));
        b.head = Mth.wrapDegrees((float) (e.getYHeadRot() - boat.now.yaw()));
    }

    static void fixed(Player player, BoatPayloads.Fix told) {
        waiting = null;
        // Not here yet, or not drawn yet: then there is nothing to put them on.
        if (!(player.level().getEntity(told.boat()) instanceof CabinBoat boat) || boat.track.empty() || Double.isNaN(boat.track.time())) {
            waiting = told;
            return;
        }
        fix = told.fix();
        Aboard b = Aboard.make(player);
        b.boat = boat;
        b.drawn = false;
        b.turned = 0;
        Vec3 at = boat.now.out(told.local());
        player.setPos(at.x, at.y, at.z);
        old(player, player.position());
        player.setYRot((float) boat.now.yaw() + told.yaw());
        player.yRotO = player.getYRot();
        player.setXRot(told.pitch());
        player.setDeltaMovement(Vec3.ZERO);
        // Answered at once: put beside the deck they are off the boat with their next step, and what they say then is no answer.
        PacketDistributor.sendToServer(new BoatPayloads.Walk(boat.getId(), fix, told.local(), told.yaw(), told.pitch(), player.onGround(), boat.track.time()));
    }

    // ---- What the player tells.

    /** Where on the boat {@code player} is, for the server; null if they are on none, and vanilla is to tell. */
    public static @Nullable BoatPayloads.Walk walk(Player player) {
        CabinBoat boat = Aboard.boat(player);
        if (boat == null || boat.track.empty()) return null;
        BoatPose now = boat.now;
        return new BoatPayloads.Walk(boat.getId(), fix, now.in(player.position()), Mth.wrapDegrees((float) (player.getYRot() - now.yaw())), player.getXRot(), player.onGround(), boat.track.time());
    }

    /** The view turns with the boat between ticks too. */
    public static float view(Player player, float yaw, float partialTick) {
        Aboard b = Aboard.of(player);
        return b == null || !b.drawn || player.isPassenger() ? yaw : yaw - b.turned * (1 - partialTick);
    }
}
