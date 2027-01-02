package dev.apoc.ark.tram;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatPose;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.boat.Deck;
import dev.apoc.ark.travel.Companions;
import dev.apoc.lib.service.Trams;
import dev.apoc.lib.service.Trams.Side;
import dev.apoc.lib.service.Trams.Track;
import dev.apoc.lib.service.Trams.Trip;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The tram (lib {@link Trams}): a {@link Deck}, so one walks about in it while it goes, and sits on its benches. It keeps to its
 * straight track and goes through whatever else is there. Not saved: with the server it is gone.
 */
public final class Tram extends Deck implements Trams.Tram {
    /** What it does, in this order. */
    private enum Doing {
        /** At the near end of its track it comes together out of sparks. */
        FORMS,
        COMES,
        /** With its doors open. */
        STANDS,
        /** It rings, and shuts them. */
        SHUTS,
        LEAVES,
        /** At the far end it goes to sparks again, as it drives on. */
        FADES
    }

    /** How long it forms and fades, in ticks; how long its doors take; when after the bell they begin to shut, and when it leaves. */
    public static final int FORMS = 60, FADES = 50, DOORS = 14;
    private static final int RINGS = 24, LEAVES = 60;
    /** With somebody in it: how long after it left it goes dark, and how long till they are elsewhere; and how long that is waited for at most. */
    private static final int DARK = 70, AWAY = 84, WAITS = 200;
    /** On the far side: how long it stays dark. */
    private static final int STILL_DARK = 14;
    /** What is on the track as it comes is struck this hard at full speed. */
    private static final float STRIKES = 40;
    private static final ResourceKey<DamageType> STRUCK = ResourceKey.create(Registries.DAMAGE_TYPE, ApocArk.id("tram"));

    /** Which doors are open: 0 none, else one more than the side; whether its lamps are on; when it began to form, or will fade (the level's time, 0 for neither); the board on its front. */
    private static final EntityDataAccessor<Byte> OPEN = SynchedEntityData.defineId(Tram.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> LIT = SynchedEntityData.defineId(Tram.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> FORMED = SynchedEntityData.defineId(Tram.class, EntityDataSerializers.LONG), FADED = SynchedEntityData.defineId(Tram.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Component> BOARD = SynchedEntityData.defineId(Tram.class, EntityDataSerializers.COMPONENT);

    // ---- The server's.
    private Track track;
    private Trip trip;
    private Doing doing = Doing.FORMS;
    private int ticks, stood;
    /** How many ticks it takes to come in. */
    private double coming;
    private boolean brings, done;
    /** Who goes with each rider: settled as it leaves, by where they are then. */
    private final Map<UUID, List<Entity>> with = new HashMap<>();
    private final List<TramSeat> seats = new ArrayList<>();

    public Tram(EntityType<?> type, Level level) {
        super(type, level);
    }

    /** One for {@code trip}; {@code brings} whether it comes with people in it, and so is there already, its lamps off. */
    public static Optional<Tram> send(ServerLevel level, Track track, Trip trip, boolean brings) {
        Tram tram = new Tram(TramLine.TRAM.get(), level);
        tram.track = track;
        tram.trip = trip;
        tram.brings = brings;
        tram.doing = brings ? Doing.COMES : Doing.FORMS;
        tram.coming = TramRide.ticks(track.before() - TramShape.LONG);
        tram.put(tram.at(-TramRide.off(tram.coming)));
        tram.entityData.set(LIT, !brings);
        tram.entityData.set(BOARD, trip.board());
        if (!brings) tram.entityData.set(FORMED, level.getGameTime());
        if (!level.addFreshEntity(tram)) return Optional.empty();
        for (int place = 0; place < TramShape.SEATS; place++) tram.seats.add(TramSeat.at(tram, place));
        return Optional.of(tram);
    }

    @Override
    public void onAddedToLevel() {
        // A client knows no more of it yet than where it was put.
        if (unheard() && level().isClientSide()) put(new BoatPose(getX(), getY(), getZ(), getYRot()));
        super.onAddedToLevel();
    }

    /** Where nothing is loaded it would neither go on nor be gone: nobody is there to see it either. */
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide() && !isRemoved()) TramLine.lost(this);
    }

    /** So far past its stop. */
    private BoatPose at(double past) {
        Vec3 way = Vec3.atLowerCornerOf(track.way().getNormal()), at = Vec3.atBottomCenterOf(track.stop()).add(way.scale(past));
        return new BoatPose(at.x, at.y, at.z, track.way().toYRot());
    }

    private void go(Doing next) {
        doing = next;
        ticks = 0;
    }

    @Override
    protected void advance(ServerLevel level) {
        prev = now;
        clock++;
        ticks++;
        switch (doing) {
            case FORMS -> {
                if (ticks >= FORMS) go(Doing.COMES);
            }
            case COMES -> {
                if (brings && ticks == STILL_DARK) entityData.set(LIT, true);
                now = at(-TramRide.off(coming - ticks));
                if (ticks >= coming) {
                    go(Doing.STANDS);
                    entityData.set(OPEN, (byte) (1 + track.doors().ordinal()));
                    TramLine.play(this, TramLine.DOORS.get(), 1);
                }
            }
            case STANDS -> {
                if (ticks >= DOORS) stood++;
                if (stood > 0 && trip.goes(this)) {
                    go(Doing.SHUTS);
                    TramLine.play(this, TramLine.BELL.get(), 2);
                }
            }
            case SHUTS -> {
                if (ticks == RINGS) {
                    entityData.set(OPEN, (byte) 0);
                    TramLine.play(this, TramLine.DOORS.get(), 1);
                }
                if (ticks >= LEAVES) go(Doing.LEAVES);
            }
            case LEAVES -> leaves(level);
            case FADES -> {
                now = at(past(TramRide.PACE));
                if (ticks > FADES + 10) done = true;
            }
        }
        strike(level);
        for (TramSeat seat : seats) if (now != prev) seat.goTo(this);
        if (now != prev) setPos(now.x(), now.y(), now.z());
        tell();
        if (done) discard();
    }

    private double past(double more) {
        return Vec3.atLowerCornerOf(track.way().getNormal()).dot(new Vec3(now.x(), now.y(), now.z()).subtract(Vec3.atBottomCenterOf(track.stop()))) + more;
    }

    private void leaves(ServerLevel level) {
        now = at(TramRide.on(ticks));
        List<ServerPlayer> riders = riders();
        if (riders.isEmpty()) {
            // Not before it is clear of the platform.
            if (TramRide.on(ticks) < track.after() - TramShape.LONG) return;
            entityData.set(FADED, level.getGameTime());
            go(Doing.FADES);
            return;
        }
        for (ServerPlayer rider : riders) {
            if (with.containsKey(rider.getUUID())) continue;
            List<Entity> along = Companions.byTram(rider, Vec3.atBottomCenterOf(track.stop()), trip::leaves);
            with.values().forEach(along::removeAll);
            with.put(rider.getUUID(), along);
        }
        if (ticks == DARK) {
            entityData.set(LIT, false);
            riders.forEach(TramLine::dark);
        }
        // Nobody is taken out of a level that is being gone through: after all of them have ticked.
        if (ticks >= AWAY) TramLine.away(this, ticks >= AWAY + WAITS);
    }

    /** Whatever is before it as it goes is thrown off the track. */
    private void strike(ServerLevel level) {
        double pace = now == prev ? 0 : pace(Vec3.ZERO).horizontalDistance();
        if (pace < 0.08 || doing == Doing.FADES || doing == Doing.LEAVES && entityData.get(LIT) == Boolean.FALSE) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBoxForCulling(), LivingEntity::isAlive)) {
            if (Aboard.deck(e) == this) continue;
            Vec3 local = now.in(e.position());
            double reach = e.getBbWidth() / 2;
            if (Math.abs(local.x) > TramShape.HALF + reach - 0.05 || local.y > 1.2 || local.y < -1 || local.z < TramShape.LONG - 2 || local.z > TramShape.LONG + reach + pace) continue;
            if (!e.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(STRUCK), this), (float) (STRIKES * pace / TramRide.PACE))) continue;
            Vec3 off = now.turnOut(new Vec3(local.x < 0 ? -0.6 : 0.6, 0.45, 0.9));
            e.setDeltaMovement(off.scale(0.6 + pace));
            e.hurtMarked = true;
        }
    }

    /** What it gave a place in it, in the last tick. */
    Vec3 way(Vec3 local) {
        return pace(local);
    }

    // ---- Who is in it.

    private boolean in(Entity e) {
        return e.getVehicle() instanceof TramSeat seat ? seat.tram() == this : Aboard.deck(e) == this && TramShape.CABIN.contains(Carrying.place(e, this));
    }

    @Override
    public List<ServerPlayer> riders() {
        return level() instanceof ServerLevel level ? level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && in(p)).toList() : List.of();
    }

    /** Whether {@code who} is in it, as it stands open. */
    boolean with(Entity who) {
        return open() && in(who);
    }

    /** Its seats, in their order. */
    public List<TramSeat> seats() {
        return seats;
    }

    /** Who goes with {@code rider}. */
    List<Entity> with(ServerPlayer rider) {
        return with.getOrDefault(rider.getUUID(), List.of()).stream().filter(e -> !e.isRemoved() && e.isAlive()).toList();
    }

    /** The free seat nearest to {@code local}. */
    Optional<TramSeat> free(Vec3 local) {
        return IntStream.range(0, seats.size()).boxed().filter(place -> !seats.get(place).isVehicle() && !seats.get(place).isRemoved())
                .min(Comparator.comparingDouble(place -> TramShape.seat(place).distanceToSqr(local))).map(seats::get);
    }

    Trip trip() {
        return trip;
    }

    /** They are elsewhere, or nowhere else than here: it goes on empty. */
    void emptied() {
        entityData.set(FADED, level().getGameTime());
        go(Doing.FADES);
    }

    // ---- As who sent for it has it.

    @Override
    public Entity entity() {
        return this;
    }

    @Override
    public Track track() {
        return track;
    }

    @Override
    public int stood() {
        return stood;
    }

    @Override
    public boolean open() {
        return doing == Doing.STANDS;
    }

    @Override
    public boolean left() {
        return doing.compareTo(Doing.LEAVES) >= 0;
    }

    @Override
    public void remove(RemovalReason reason) {
        boolean first = !isRemoved();
        super.remove(reason);
        if (level().isClientSide() || !first) return;
        seats.forEach(Entity::discard);
        if (trip != null) trip.over(this);
    }

    // ---- For all to see.

    /** Which of its doors are open, or opening. */
    public @Nullable Side openSide() {
        byte open = entityData.get(OPEN);
        return open == 0 ? null : Side.values()[open - 1];
    }

    public boolean lit() {
        return entityData.get(LIT);
    }

    public Component board() {
        return entityData.get(BOARD);
    }

    /** When it began to form, by the level's time; 0 if it came with people in it. */
    public long formed() {
        return entityData.get(FORMED);
    }

    /** When it began to fade; 0 if it has not. */
    public long faded() {
        return entityData.get(FADED);
    }

    // ---- A client's: how far its doors are open, from 0 to 1, a tick ago and now; and what has been begun for it.
    public float door, doorWas;
    public @Nullable Side doorSide;
    public boolean forming, fading;

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            listed();
            return;
        }
        shown();
        Side open = openSide();
        if (open != null) doorSide = open;
        doorWas = door;
        door = Math.clamp(door + (open != null ? 1F : -1F) / DOORS, 0, 1);
    }

    // ---- As a deck.

    @Override
    protected List<AABB> solid() {
        return TramShape.solid(openSide());
    }

    @Override
    protected boolean far(Vec3 local, double reach) {
        return TramShape.far(local, reach);
    }

    /** How far she went in the last tick, in blocks. */
    public double pace() {
        return pace(Vec3.ZERO).length();
    }

    /** Whether a place in the world is in her saloon. */
    public boolean holds(Vec3 at) {
        return TramShape.CABIN.contains(now.in(at));
    }

    @Override
    protected boolean within(Vec3 local) {
        return TramShape.within(local);
    }

    @Override
    protected double floor() {
        return TramShape.FLOOR;
    }

    @Override
    protected AABB roofed() {
        return TramShape.ROOFED;
    }

    @Override
    protected boolean ghostly() {
        return true;
    }

    /** While it forms and fades there is nothing to run into, but the floor for whoever is still in it. */
    @Override
    public boolean sinking() {
        return faded() != 0;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 a = now.out(new Vec3(-TramShape.HALF, 0, -TramShape.LONG)), b = now.out(new Vec3(TramShape.HALF, TramShape.TOP + 1, TramShape.LONG));
        return new AABB(a, b).inflate(0.5);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256 * 256;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OPEN, (byte) 0).define(LIT, true).define(FORMED, 0L).define(FADED, 0L).define(BOARD, Component.empty());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
