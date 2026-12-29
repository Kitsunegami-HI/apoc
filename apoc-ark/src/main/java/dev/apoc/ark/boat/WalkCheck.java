package dev.apoc.ark.boat;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;

/**
 * What a player's client says of their walk aboard, by vanilla's rules for any walk ({@code handleMovePlayer}): no further in
 * a tick than those let anyone go, not through the boat's walls, not into blocks where their client had the boat, and up in
 * the air no longer than any. Whoever comes aboard does so onto the boat, or its ladder. Refused, they are told where they
 * are. Those on no boat are none of its business.
 */
public final class WalkCheck {
    private static final Logger LOG = LogUtils.getLogger();
    /** Vanilla's: how far one may go in a packet, in blocks, squared; how far off the way it reckons itself one may end up, squared. */
    private static final double FAR = 100, OFF = 0.0625;

    /** The player's connection, by a mixin. */
    public interface Connection {
        /** Whether the client has yet to answer a teleport; asks again if that takes long. */
        boolean apoc_ark$awaiting();

        void apoc_ark$floats(boolean floats);

        boolean apoc_ark$inTheAir();
    }

    private WalkCheck() {}

    public static void walked(ServerPlayer player, BoatPayloads.Walk walk) {
        if (!Double.isFinite(walk.local().lengthSqr()) || !Double.isFinite(walk.seen()) || !Float.isFinite(walk.yaw()) || !Float.isFinite(walk.pitch())) return;
        if (!(player.level().getEntity(walk.boat()) instanceof CabinBoat boat)) return;
        Aboard b = Aboard.make(player);
        double seen = Math.clamp(walk.seen(), boat.clock - BoatTrack.KEPT, boat.clock);
        if (player.isPassenger()) {
            if (Aboard.boat(player) == boat) b.lag = boat.clock - seen;
            return;
        }
        Connection connection = (Connection) player.connection;
        // What was said before the client had the last word of the server's.
        if (connection.apoc_ark$awaiting() || b.unanswered >= 0 && walk.fix() != b.fix) return;
        boolean answers = b.unanswered >= 0;
        b.unanswered = -1;

        BoatPose pose = boat.at(seen);
        Vec3 to = walk.local(), there = pose.out(to);
        boolean comes = b.boat != boat;
        Vec3 was = comes ? player.position() : b.seenAt, from = comes ? pose.in(was) : b.local, first = comes ? from : b.first;
        int steps = ++b.steps > 5 ? 1 : b.steps;
        boolean fast = to.distanceToSqr(first) - player.getDeltaMovement().lengthSqr() > FAR * steps && !player.getServer().isSingleplayerOwner(player.getGameProfile());
        if (comes && (boat.sinking() || fast || !onto(player, boat, to))) {
            refuse(player, "came aboard from where there is no way");
            player.connection.teleport(was.x, was.y, was.z, player.getYRot(), player.getXRot());
            return;
        }
        // Where the server has just put them is not theirs to be blamed for.
        String wrong = fast ? "too quickly" : comes ? wrong(player, boat, from, to, was, there) : answers && to.equals(from) ? null
                : Carrying.within(to) ? wrong(player, boat, from, to, was, there) : "away from the boat while";
        if (wrong != null) {
            // Its picture of the boat has glided on past where that is here: no telling. The next will do.
            if (walk.seen() > boat.clock) return;
            refuse(player, "moved " + wrong + " aboard");
            if (comes) player.connection.teleport(was.x, was.y, was.z, player.getYRot(), player.getXRot());
            else Carrying.fix(player, b);
            return;
        }

        Vec3 step = to.subtract(from);
        if (player.onGround() && !walk.onGround() && step.y > 0) player.jumpFromGround();
        b.lag = boat.clock - seen;
        Vec3 began = b.first;
        Carrying.aboard(player, boat, to, walk.yaw());
        if (!comes) b.first = began;
        b.seenAt = there;
        Carrying.place(player, b);
        player.setXRot(Mth.clamp(walk.pitch(), -90, 90));
        player.setOnGroundWithMovement(walk.onGround(), step);
        player.doCheckFallDamage(step.x, step.y, step.z, walk.onGround());
        // What they throw or shoot has the boat's way on it, as from any vehicle.
        player.setKnownMovement(boat.now.turnOut(step).add(boat.pace(to)));
        if (step.y > 0) player.resetFallDistance();
        if (walk.onGround()) player.tryResetCurrentImpulseContext();
        player.checkMovementStatistics(step.x, step.y, step.z);
        connection.apoc_ark$floats(step.y >= -0.03125 && floats(player) && connection.apoc_ark$inTheAir());
        player.connection.resetPosition();
        steps(player, b, step);
    }

    /** Whether at {@code to} they are on the boat, or on its ladder. */
    private static boolean onto(ServerPlayer player, CabinBoat boat, Vec3 to) {
        return BoatShape.LADDER.contains(to) || Boxes.in(boat.solid(), Carrying.box(player, to).expandTowards(0, -0.1, 0));
    }

    /** What is wrong with a walk on the boat from {@code from} to {@code to}, in the world from {@code was} to {@code there}; null if nothing is. */
    private static String wrong(ServerPlayer player, CabinBoat boat, Vec3 from, Vec3 to, Vec3 was, Vec3 there) {
        if (player.noPhysics || player.isSleeping()) return null;
        if (!player.gameMode.isCreative()) {
            Vec3 step = to.subtract(from);
            AABB stood = Carrying.box(player, from);
            Vec3 got = BoatShape.within(stood, step) ? BoatShape.slide(boat.solid(true), stood, BoatShape.along(stood, step), player.maxUpStep(), player.onGround())
                    : Boxes.slide(boat.solid(), stood, step, player.maxUpStep(), player.onGround());
            if (step.subtract(got).horizontalDistanceSqr() > OFF) return "through the boat";
            Vec3 way = there.subtract(was);
            if (way.subtract(Entity.collideBoundingBox(player, way, at(player, was), player.level(), List.of())).horizontalDistanceSqr() > OFF) return "through blocks";
        }
        AABB old = at(player, was), box = at(player, there).deflate(1.0E-5);
        VoxelShape before = Shapes.create(old.deflate(1.0E-5));
        for (VoxelShape block : player.level().getBlockCollisions(player, box)) if (!Shapes.joinIsNotEmpty(block, before, BooleanOp.AND)) return "into blocks";
        return null;
    }

    private static AABB at(ServerPlayer player, Vec3 feet) {
        return player.getDimensions(player.getPose()).makeBoundingBox(feet);
    }

    /** Vanilla's question, the boat counting as ground. */
    private static boolean floats(ServerPlayer player) {
        return !player.isSpectator() && !player.getServer().isFlightAllowed() && !player.mayFly() && !player.hasEffect(MobEffects.LEVITATION) && !player.isFallFlying()
                && !player.isAutoSpinAttack() && !player.onClimbable() && !Carrying.under(player, 0, 0, 0.55);
    }

    /** Vanilla has a player heard by the others as it goes the way they went. */
    private static void steps(ServerPlayer player, Aboard b, Vec3 step) {
        if (!player.onGround() || (b.stride += step.horizontalDistance() * 0.6) < 1) return;
        b.stride = 0;
        if (player.isCrouching()) return;
        var sound = Blocks.SPRUCE_PLANKS.defaultBlockState().getSoundType(player.level(), player.blockPosition(), player);
        player.playSound(sound.getStepSound(), sound.getVolume() * 0.15f, sound.getPitch());
    }

    private static void refuse(ServerPlayer player, String why) {
        LOG.warn("{} {}!", player.getGameProfile().getName(), why);
    }

    /**
     * A place in the world, from one who was aboard: they have left. They go on from where their client last had them there,
     * and what vanilla then makes of the step is vanilla's own. False if that was said before they were put on the boat.
     */
    public static boolean ashore(ServerPlayer player) {
        Aboard b = Aboard.of(player);
        if (b == null || b.boat == null || player.isPassenger()) return true;
        if (b.unanswered >= 0) return false;
        Carrying.forget(b);
        player.setPos(b.seenAt.x, b.seenAt.y, b.seenAt.z);
        player.connection.resetPosition();
        return true;
    }
}
