package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.service.WalkableBoats;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.ai.boat.OverSideGoal;
import dev.apoc.mobs.ai.boat.Place;
import dev.apoc.mobs.ai.boat.StepOffGoal;
import dev.apoc.mobs.entity.Boats;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/** Following her player onto a moving boat and ashore again. While he swims she keeps her place. A fight is {@link Fight}'s. */
public final class BoatGoal extends Goal {
    private static final int CLIMB = 15, LOOK = 10;
    /** Blocks from the hull and blocks a tick. */
    private static final double REACH = 3, SLOW = 1.0 / 20;

    private final CompanionEntity her;
    private @Nullable Entity boat;
    private @Nullable Vec3 last;
    private @Nullable Place across, rail;
    private double start, floor;
    private int over, landing;
    private boolean swimming;
    private long next, look;
    private float waterCost;

    public BoatGoal(CompanionEntity her) {
        this.her = her;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    static boolean follows(CompanionEntity her) {
        OrderKind order = Squads.orders(her.getOwnerUUID()).standing(her.getUUID()).kind();
        return order == OrderKind.FOLLOW || order == OrderKind.REGROUP;
    }

    private static boolean idle(CompanionEntity her) {
        var brain = SquadBrains.of(her);
        if (brain != null && brain.fighting()) return false;
        Job.Kind job = her.body().job().kind();
        return job == Job.Kind.FORMATION || job == Job.Kind.HOLD || job == Job.Kind.STAY || job == Job.Kind.SOCIAL;
    }

    /** A job can take over her movement only once she is off the bench. */
    public static boolean canSit(CompanionEntity her) {
        if (!Roster.keepsSnapshot(her)) return false;
        if (!Duty.free(her)) return true;
        var order = Squads.orders(her.getOwnerUUID()).standing(her.getUUID());
        return idle(her) && (order.kind() != OrderKind.HOLD && order.kind() != OrderKind.MOVE_TO || order.target() == null);
    }

    private @Nullable Place post() {
        var brain = SquadBrains.of(her);
        return brain == null ? null : brain.post(her);
    }

    private boolean onRoof() {
        return her.aboard() != null && !her.isPassenger() && her.onGround() && her.getY() > her.aboard().getY() + 1
                && Boats.walkable().way(her, her.position()).isEmpty();
    }

    @Override
    public boolean canUse() {
        if (her.getOwnerUUID() == null || her.level().isClientSide()) return false;
        long now = her.level().getGameTime();
        if (her.aboard() == null && boat == null) {
            if (now < look) return false;
            look = now + LOOK;
        }
        ServerPlayer owner = SquadBrains.withOwner(her);
        if (owner == null || her.isVehicle() || !Duty.free(her)) return false;
        if (across != null || landing > 0) return boat != null && !boat.isRemoved();
        if (swimming) return boat != null && !boat.isRemoved() && her.isInWater() && follows(her)
                && Decks.under(owner) == null && her.distanceToSqr(owner) < CatchUp.REJOIN_SQR
                && Boats.near((ServerLevel) her.level(), her.position(), REACH) == boat;
        if (her.aboard() == null) {
            Place post = post();
            Entity to = post == null ? Decks.under(owner) : post.on();
            if (to == null || to.isRemoved() || her.isPassenger()) return false;
            if (post == null && (!follows(her) || her.distanceToSqr(owner) >= CatchUp.REJOIN_SQR)) return false;
            boat = to;
            return true;
        }
        if (!onRoof() && !idle(her)) return false;
        if (follows(her) && !her.isPassenger() && her.distanceToSqr(owner) >= CatchUp.REJOIN_SQR) return false;
        boat = her.aboard();
        return true;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        next = 0;
        waterCost = her.getPathfindingMalus(PathType.WATER);
        her.setPathfindingMalus(PathType.WATER, 0);
        her.getNavigation().stop();
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.LOWERED);
    }

    @Override
    public void stop() {
        her.setPathfindingMalus(PathType.WATER, waterCost);
        her.getNavigation().stop();
        boat = null;
        across = rail = null;
        last = null;
        landing = 0;
        swimming = false;
    }

    @Override
    public void tick() {
        ServerPlayer owner = SquadBrains.withOwner(her);
        if (owner == null || boat == null || boat.isRemoved() || !Duty.free(her)) return;
        WalkableBoats boats = Boats.walkable();
        boolean slow = last != null && boat.position().subtract(last).horizontalDistance() < SLOW;
        last = boat.position();
        if (across != null) {
            cross(boats);
            return;
        }
        // Let go for a tick before asking which side she came down on.
        if (landing > 0) {
            landing--;
            return;
        }
        if (onRoof()) {
            board(boats);
            return;
        }
        if (!follows(her)) {
            Place post = post();
            if (post == null || post.on() != boat || her.isPassenger()) her.getNavigation().stop();
            else if (her.aboard() == null) board(boats);
            else {
                Vec3 at = post.now();
                if (at.subtract(her.position()).horizontalDistance() > 0.3) walk(at, 1);
                else her.getNavigation().stop();
            }
            return;
        }
        if (swimming) {
            // Clear the stern before taking up a place in formation, which may still be under the boat.
            walk(owner.position(), Body.RUN);
            return;
        }
        Entity his = Decks.under(owner);
        if (her.aboard() == null) {
            if (his == boat) board(boats);
            return;
        }
        var brain = SquadBrains.of(her);
        if (brain != null && brain.fighting()) return;
        if (her.distanceToSqr(owner) >= CatchUp.REJOIN_SQR) {
            if (her.isPassenger()) her.stopRiding();
            return;
        }
        if (his == boat || owner.isInWater()) {
            rest(boats, owner);
        } else if (his == null && slow && owner.onGround() && !owner.isPassenger()
                && !owner.level().noBlockCollision(owner, owner.getBoundingBox().move(0, -0.08, 0))) {
            if (her.isPassenger()) her.stopRiding();
            else ashore(boats, owner);
        } else her.getNavigation().stop();
    }

    private void board(WalkableBoats boats) {
        Vec3 deck = boats.deck(boat, her).orElse(null);
        if (deck == null) {
            her.getNavigation().stop();
            return;
        }
        Vec3 side = boats.side(boat, her.position());
        if (her.aboard() == null && Boats.near((ServerLevel) her.level(), her.position(), REACH) != boat) {
            if (her.isInWater()) {
                her.getNavigation().stop();
                her.setDeltaMovement(side.subtract(her.position()).normalize().scale(0.18));
            } else walk(side, Body.RUN);
            return;
        }
        her.getNavigation().stop();
        if (!her.onGround() && !her.isInWater()) return;
        rail = her.aboard() == null ? Place.on(boat, side) : null;
        across = Place.on(boat, deck);
        floor = deck.y - boat.getY();
        start = her.getY() - boat.getY();
        over = 0;
        cross(boats);
    }

    /** A place aboard moves with her. A landing on the quay stays where it was. */
    private void cross(WalkableBoats boats) {
        boats.hold(boat, her, 1);
        Vec3 to = across.now();
        Vec3 by = OverSideGoal.step(her.position(), boat.getY() + start, to, boat.getY() + floor, over, CLIMB);
        // Coming aboard she pulls herself to the rail as she rises. Leaving she reaches it at the top of the climb.
        int atRail = across.on() == null ? 8 : 5;
        if (rail != null && over < atRail) {
            Vec3 side = rail.now().subtract(her.position()).scale(1.0 / (atRail - over));
            by = new Vec3(side.x, by.y, side.z);
        }
        her.setDeltaMovement(by);
        her.resetFallDistance();
        if (++over == CLIMB) {
            across = rail = null;
            landing = 2;
        }
    }

    private void rest(WalkableBoats boats, ServerPlayer owner) {
        if (her.isPassenger()) return;
        Entity seat = canSit(her) ? boats.seat(boat, her).orElse(null) : null;
        if (seat == null) {
            // One pace out onto the nearer deck, clear of the doorway.
            Vec3 at = boats.deck(boat, owner).orElse(null);
            if (at == null) {
                her.getNavigation().stop();
                return;
            }
            Vec3 away = at.subtract(boat.position()).multiply(1, 0, 1).normalize();
            Vec3 beside = at.add(away);
            walk(boats.way(her, beside).isPresent() ? beside : at, 1);
        } else if (Math.abs(seat.getY() - her.getY()) < 0.6 && seat.position().subtract(her.position()).horizontalDistance() < 1 && her.startRiding(seat)) {
            her.getNavigation().stop();
        } else walk(seat.position(), 1);
    }

    private void ashore(WalkableBoats boats, ServerPlayer owner) {
        Vec3 side = boats.side(boat, owner.position());
        Vec3 out = owner.position().subtract(side).multiply(1, 0, 1).normalize();
        Vec3 ground = StepOffGoal.landing(her, side, out, REACH, box -> !her.level().containsAnyLiquid(box)
                && her.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != her && !e.isSpectator()).isEmpty());
        Vec3 edge = boats.deck(boat, owner).orElse(null);
        if (edge == null) return;
        if (ground == null) {
            Vec3 aft = Vec3.directionFromRotation(0, boat.getYRot()).scale(-1);
            Vec3 beam = new Vec3(-aft.z, 0, aft.x);
            double toward = Math.copySign(1.8, owner.position().subtract(boat.position()).dot(beam));
            side = boats.side(boat, boat.position().add(aft.scale(12)).add(beam.scale(toward)));
            edge = new Vec3(side.x - aft.x, edge.y, side.z - aft.z);
        }
        if (edge.subtract(her.position()).horizontalDistance() > 0.45) {
            walk(edge, 1);
            return;
        }
        her.getNavigation().stop();
        swimming = ground == null;
        rail = swimming ? null : Place.on(boat, side);
        across = swimming ? Place.on(boat, side) : Place.on(null, ground);
        start = floor = her.getY() - boat.getY();
        over = 0;
        cross(boats);
    }

    private void walk(Vec3 to, double pace) {
        long now = her.level().getGameTime();
        if (now < next) return;
        next = now + LOOK;
        her.getNavigation().moveTo(to.x, to.y, to.z, pace);
    }
}
