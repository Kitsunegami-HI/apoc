package dev.apoc.ark.boat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A boat people walk about on while it sails ({@link Carrying}). The server steers it, for whoever sits at its helm, and
 * tells where it is every tick; clients draw it a little late, between two of those ({@link BoatTrack}). On either side it
 * has its new pose before anything else in a tick moves, beside the one before.
 *
 * <p>It stays where it is left, and is saved with its chunk. With nobody aboard and no way on her it does nothing but look,
 * once a second, whether the water is still where it was.
 */
public final class CabinBoat extends Entity {
    private static final List<CabinBoat> SERVER = new CopyOnWriteArrayList<>(), CLIENT = new CopyOnWriteArrayList<>();
    /** How much of the engine's way is lost to each piece of thin ice. */
    private static final double BREAKING = 0.97;
    /** Ticks for the swell to have her as people come aboard, and to let her be once they left. */
    private static final double SETTLES = 40;

    /** Where it was a tick ago and where it is. */
    BoatPose prev = new BoatPose(0, 0, 0, 0), now = prev;
    final BoatTrack track = new BoatTrack();

    public CabinBoat(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setInvulnerable(true);
    }

    /** The boats of {@code level}, on its own side. */
    static List<CabinBoat> in(Level level) {
        List<CabinBoat> all = level.isClientSide() ? CLIENT : SERVER;
        if (all.isEmpty()) return List.of();
        for (CabinBoat boat : all) if (boat.level() != level) return all.stream().filter(b -> b.level() == level).toList();
        return all;
    }

    /** Lets go of the server's that were removed while nobody could see them: then none is told that it leaves the level. */
    static void sweep() {
        SERVER.removeIf(Entity::isRemoved);
    }

    static void gone(Level level) {
        (level.isClientSide() ? CLIENT : SERVER).removeIf(boat -> boat.level() == level);
    }

    public BoatPose pose() {
        return now;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (track.empty()) put(new BoatPose(getX(), getY(), getZ(), now.yaw()));
        (level().isClientSide() ? CLIENT : SERVER).add(this);
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        (level().isClientSide() ? CLIENT : SERVER).remove(this);
        // Whoever is on it falls, going as fast as it went.
        for (Entity e : List.copyOf(aboard)) Carrying.leave(e, Aboard.make(e));
    }

    /** It is there, at rest. */
    public void put(BoatPose pose) {
        prev = now = pose;
        speed = turn = 0;
        setPos(pose.x(), pose.y(), pose.z());
        setYRot((float) Mth.wrapDegrees(pose.yaw()));
    }

    // ---- The server's.

    /** Who stands on it: whoever goes with it as it goes. Those in its seats go with those. */
    final Set<Entity> aboard = new LinkedHashSet<>();
    private final Map<BoatShape.Place, BoatSeat> seats = new EnumMap<>(BoatShape.Place.class);
    /** Its count of ticks: what clients say they saw is by this. */
    int clock;
    private double speed, turn;
    /** How far the swell has it, from 0 to 1. */
    private double swell;
    /** Whether it still rises or sinks to where the water has it. */
    private boolean settles;
    private boolean told;

    public int clock() {
        return clock;
    }

    /** Blocks a tick, ahead. */
    public double speed() {
        return speed;
    }

    /** How far the last tick took a place on it, in the world. */
    Vec3 pace(Vec3 local) {
        return now.out(local).subtract(prev.out(local));
    }

    /** Whether it lies still and nobody is on it: nothing is done or said then. */
    public boolean asleep() {
        return speed == 0 && turn == 0 && swell == 0 && !settles && aboard.isEmpty() && helmsman() == null;
    }

    @Nullable ServerPlayer helmsman() {
        BoatSeat seat = seats.get(BoatShape.Place.HELM);
        return seat != null && seat.getFirstPassenger() instanceof ServerPlayer player ? player : null;
    }

    /** One tick on, before anybody in the level moves. */
    void advance(ServerLevel level) {
        prev = now;
        clock++;
        if (!level.isPositionEntityTicking(blockPosition())) return;
        boolean looks = (clock + getId()) % 20 == 0;
        if (looks || seats.isEmpty()) for (BoatShape.Place place : BoatShape.Place.values()) seats.compute(place, (p, seat) -> seat != null && !seat.isRemoved() ? seat : BoatSeat.at(this, p));
        if (!asleep() || looks) sail(level);
        for (BoatSeat seat : seats.values()) seat.follow();
        if (now.equals(prev)) {
            told = false;
            return;
        }
        // It has lain still until now, for all that clients know.
        if (!told) tell(clock - 1, prev);
        tell(clock, now);
        told = true;
    }

    private void tell(int tick, BoatPose pose) {
        track.mark(tick, pose);
        BoatPayloads.toWatchers(this, new BoatPayloads.At(getId(), tick, pose));
    }

    private void sail(ServerLevel level) {
        AABB about = Waters.reach(now).inflate(2);
        if (!level.hasChunksAt(Mth.floor(about.minX), Mth.floor(about.minZ), Mth.floor(about.maxX), Mth.floor(about.maxZ))) {
            speed = turn = 0;
            return;
        }
        ServerPlayer helmsman = helmsman();
        int ahead = helmsman == null ? 0 : push(helmsman.zza), starboard = helmsman == null ? 0 : -push(helmsman.xxa);
        boolean peopled = helmsman != null || !aboard.isEmpty() || seats.values().stream().anyMatch(Entity::isVehicle);
        speed = Helm.speed(speed, ahead);
        turn = Helm.turn(turn, starboard, speed);
        swell = Helm.towards(swell, peopled || speed != 0 ? 1 : 0, 1 / SETTLES);

        OptionalDouble surface = Waters.surface(level, now);
        double heave = swell * (0.03 * Math.sin(clock * Mth.TWO_PI / 97) + 0.02 * Math.sin(clock * Mth.TWO_PI / 61));
        // With no water under her she falls until she lies on something.
        double sinks = surface.isPresent() ? surface.getAsDouble() + heave - now.y() : -1, dy = Math.clamp(sinks * 0.15, -0.15, 0.15);
        if (Math.abs(dy) < 1.0E-5) dy = 0;
        settles = dy != 0;
        if (speed == 0 && turn == 0 && dy == 0) return;

        Waters waters = Waters.about(level, this, now);
        double course = Math.toRadians(now.yaw() + turn), dx = -Math.sin(course) * speed, dz = Math.cos(course) * speed;
        speed *= Math.pow(BREAKING, waters.breakAt(level, now.moved(dx, dy, dz, turn)));
        BoatDrift.Got got = new BoatDrift(now, waters.solid()).go(now, dx, dy, dz, turn);
        now = got.pose();
        if (!got.turned()) turn = 0;
        settles &= got.rose();
        // Aground: the keel is on the bottom, the water lower than it would float.
        if (!got.rose() && sinks < -0.2) speed = Math.abs(speed) < 0.01 ? 0 : speed * 0.8;
        if (Math.abs(got.aside()) == 180) speed = 0;
        else if (got.aside() != 0) {
            // What it runs along takes some of its way, and turns it alongside.
            speed *= Math.cos(Math.toRadians(got.aside()));
            if (Math.abs(got.aside()) < 60) turn = Helm.towards(turn, Math.signum(got.aside()) * 0.5, 0.15);
        }
        setPos(now.x(), now.y(), now.z());
        setYRot((float) Mth.wrapDegrees(now.yaw()));
    }

    private static int push(float input) {
        return input > 0.1f ? 1 : input < -0.1f ? -1 : 0;
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        BoatPayloads.to(player, new BoatPayloads.At(getId(), clock, now));
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy()) seats.values().forEach(Entity::discard);
    }

    /** Where it was at {@code time} by its count, for all that anyone could have seen. */
    BoatPose at(double time) {
        return track.empty() || time >= track.newest() ? now : track.at(time);
    }

    // ---- The client's.

    /** Before anything moves in this tick, it is where it will be drawn at its end. */
    void follow() {
        prev = now;
        if (track.empty()) return;
        now = track.next(pose -> new BoatDrift(prev, Waters.about(level(), this, prev).solid()).free(pose));
        setPos(now.x(), now.y(), now.z());
    }

    /** How many ticks behind the last word of it that came it is drawn; less than none if it glides on past that. */
    public double behind() {
        return track.empty() ? 0 : track.behind();
    }

    /** Where it is drawn between two ticks. */
    public BoatPose drawn(float partialTick) {
        return prev.lerp(now, partialTick);
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            // Its chunk was let go of and taken up again before it was unloaded: it left the level, but did not join it anew.
            if (!SERVER.contains(this)) SERVER.add(this);
            return;
        }
        xo = xOld = prev.x();
        yo = yOld = prev.y();
        zo = zOld = prev.z();
        yRotO = (float) prev.yaw();
        setYRot((float) now.yaw());
    }

    /** Its own word of where it is does ({@link BoatPayloads.At}). */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    @Override
    public AABB getBoundingBoxForCulling() {
        return Waters.reach(now).inflate(1);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 200 * 200;
    }

    // ---- Saved: where it lies, and its heading to the full, or who is saved on it would not be where they were.

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        put(new BoatPose(getX(), getY(), getZ(), tag.getDouble("heading")));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putDouble("heading", now.yaw());
    }

    /** Its seats, once it has ticked. */
    public List<BoatSeat> seats() {
        return new ArrayList<>(seats.values());
    }
}
