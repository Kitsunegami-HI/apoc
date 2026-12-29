package dev.apoc.ark.boat;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.boat.BoatShape.Fixture;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A boat people walk about on while it sails ({@link Carrying}). The server steers it, for whoever sits at its helm, and
 * tells where it is every tick; clients draw it a little late, between two of those ({@link BoatTrack}). On either side it
 * has its new pose before anything else in a tick moves, beside the one before.
 *
 * <p>It stays where it is left, and is saved with its chunk. With nobody aboard and no way on her it does nothing but look,
 * once a second, whether the water is still where it was; and its engine is heard and burns fuel, if that was left on.
 *
 * <p>What one does on it by hand, its doors, switches and lockers, is {@link Fittings}' and has its places in {@link BoatShape}.
 */
public final class CabinBoat extends Entity {
    private static final List<CabinBoat> SERVER = new CopyOnWriteArrayList<>(), CLIENT = new CopyOnWriteArrayList<>();
    /** How much of the engine's way is lost to each piece of thin ice. */
    private static final double BREAKING = 0.97;
    /** Ticks for the swell to have her as people come aboard, and to let her be once they left. */
    private static final double SETTLES = 40;
    /** Ticks after she is lost until the lockers come up and until she breaks up. */
    private static final int LOCKERS = 60, BREAKS_UP = 300;

    /** Where it was a tick ago and where it is. */
    BoatPose prev = new BoatPose(0, 0, 0, 0), now = prev;
    final BoatTrack track = new BoatTrack();

    public CabinBoat(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setInvulnerable(true);
    }

    // ---- What is on or off aboard, for all to see.

    private static final EntityDataAccessor<Byte> ON = SynchedEntityData.defineId(CabinBoat.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> HULL = SynchedEntityData.defineId(CabinBoat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FUEL = SynchedEntityData.defineId(CabinBoat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DERELICT = SynchedEntityData.defineId(CabinBoat.class, EntityDataSerializers.BOOLEAN);

    /** Whether its engine works against somebody who holds it, or a chain: to be heard. */
    private static final EntityDataAccessor<Boolean> LABOURS = SynchedEntityData.defineId(CabinBoat.class, EntityDataSerializers.BOOLEAN);

    public boolean labours() {
        return entityData.get(LABOURS);
    }

    /** Whether it is on; a door: whether it is open. */
    public boolean on(Fixture fixture) {
        return (entityData.get(ON) >> fixture.ordinal() & 1) != 0;
    }

    public void set(Fixture fixture, boolean on) {
        if (fixture == Fixture.HATCH || on && !fixture.isDoor() && (derelict() || sinking() || fixture == Fixture.ENGINE && fuelPercent() == 0)) return;
        int bit = 1 << fixture.ordinal();
        entityData.set(ON, (byte) (on ? entityData.get(ON) | bit : entityData.get(ON) & ~bit));
    }

    /** What is in one of its lockers. */
    public Container locker(Fixture fixture) {
        return lockers.stream().filter(locker -> locker.fixture == fixture).findFirst().orElseThrow();
    }

    boolean hasLockers() {
        return !isRemoved() && sunk < LOCKERS;
    }

    /** All that is solid to who is aboard, in its own space. */
    List<AABB> solid() {
        return solid(false);
    }

    /** That to who is {@code within} its bulwark ({@link BoatShape#within}). */
    List<AABB> solid(boolean within) {
        return BoatShape.solid(on(Fixture.DOOR_AFT), on(Fixture.DOOR_FORE), within);
    }

    /** Whether {@code at}, in the world, is in the cabin. */
    public boolean inCabin(Vec3 at) {
        return BoatShape.CABIN.contains(now.in(at));
    }

    @Override
    public InteractionResult interactAt(Player player, Vec3 at, InteractionHand hand) {
        // Whoever aims at one of its fixtures says where that is in its own space (BoatAim).
        BoatShape.Aim aim = hand == InteractionHand.MAIN_HAND && !player.isSpectator() ? BoatShape.at(at, this::on) : null;
        if (aim == null) return InteractionResult.PASS;
        if (player instanceof ServerPlayer user) Fittings.use(this, user, aim.fixture(), at);
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        return true;
    }

    /** What the use key does to {@code fixture}, for whoever aims at it. */
    public Component use(Fixture fixture) {
        if (fixture == Fixture.HATCH) return derelict() ? Component.translatable("apoc_ark.boat.use.hatch.derelict", hullPercent())
                : Component.translatable("apoc_ark.boat.use.hatch.on", hullPercent(), fuelPercent());
        return Component.translatable("apoc_ark.boat.use." + (fixture.isDoor() ? "door" : fixture.isLocker() ? "locker" : fixture.key()) + (on(fixture) ? ".off" : ".on"));
    }

    public int hullPercent() {
        return entityData.get(HULL);
    }

    public int fuelPercent() {
        return entityData.get(FUEL);
    }

    public boolean derelict() {
        return entityData.get(DERELICT);
    }

    public boolean sinking() {
        return hullPercent() == 0;
    }

    /** As much as one can see of the damage from the percentage alone. */
    public boolean holed() {
        return hullPercent() <= 33;
    }

    Component state() {
        return Component.translatable("apoc_ark.boat.state", hullPercent(), fuelPercent());
    }

    /** The boats of {@code level}, on its own side. */
    public static List<CabinBoat> in(Level level) {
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

    /** A structure turns her with its pier, and says so as of any entity: her own heading is finer, but knows nothing of that. */
    private double heading(double own) {
        return Math.abs(Mth.wrapDegrees(own - getYRot())) < 0.01 ? own : getYRot();
    }

    /** Whether she is there at all is settled first. */
    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return chance >= 1 && super.broadcastToPlayer(player);
    }

    public BoatPose pose() {
        return now;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (track.empty()) {
            double was = speed;
            put(new BoatPose(getX(), getY(), getZ(), heading(now.yaw())));
            speed = was;
        }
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

    /** Who stands on it or holds it: whoever goes with it as it goes. Those in its seats go with those. */
    final Set<Entity> aboard = new LinkedHashSet<>();
    /** Who has said since its last step that they hold it, and what they leave it of its pace; and the chains it was said to be on. */
    private final Map<Entity, Float> holders = new HashMap<>();
    private final List<Chain> moored = new ArrayList<>();
    /** What all of them leave it for this step, and the chains it is on. */
    private double left = 1;
    private List<Chain> chains = List.of();
    private final Map<BoatShape.Place, BoatSeat> seats = new EnumMap<>(BoatShape.Place.class);
    /** Its count of ticks: what clients say they saw is by this. */
    int clock;
    private double speed, turn;
    /** How far the swell has it, from 0 to 1. */
    private double swell;
    /** Whether it still rises or sinks to where the water has it. */
    private boolean settles;
    private boolean told;
    /** Ticks until the engine is next heard. */
    private int quiet;
    private float hull = Hull.WHOLE;
    private int fuel = tank();
    private int sunk;
    /** How likely one that came with a structure is there at all: settled once she first ticks, and only where there is water. */
    private float chance = 1;
    final List<Fittings.Locker> lockers = List.of(new Fittings.Locker(this, Fixture.LOCKER_LIFESAVING), new Fittings.Locker(this, Fixture.LOCKER_TOOLS));

    public int clock() {
        return clock;
    }

    /** What the server keeps, before rounding for whoever looks at her. */
    public float hull() {
        return hull;
    }

    public int fuel() {
        return fuel;
    }

    public static int tank() {
        return Hull.tank(ArkConfig.canisterMinutes());
    }

    void fuel(int left) {
        int full = tank();
        fuel = Math.clamp(left, 0, full);
        entityData.set(FUEL, Hull.percent(fuel, full));
    }

    void condition(float points, int left, boolean derelict) {
        entityData.set(DERELICT, derelict);
        fuel(derelict ? 0 : left);
        hull(points);
    }

    /** Setting her hull by hand also puts a derelict back in order once she is whole. */
    public void hull(float points) {
        if (sinking()) return;
        double was = Hull.pace(hull);
        hull = Math.clamp(points, 0, Hull.WHOLE);
        entityData.set(HULL, Hull.percent(hull, Hull.WHOLE));
        if (hull == Hull.WHOLE || sinking()) entityData.set(DERELICT, false);
        double pace = Hull.pace(hull);
        if (pace < was) say(pace == 0.8 ? "battered" : "holed");
        if (!sinking()) return;
        set(Fixture.ENGINE, false);
        set(Fixture.LAMP, false);
        set(Fixture.LIGHTS, false);
        entityData.set(LABOURS, false);
        moored.clear();
        chains = List.of();
    }

    /** Only a knock or blast rings out at full volume. */
    void damage(float points, float volume) {
        if (points <= 0 || derelict() || sinking()) return;
        hull(hull - points);
        if (volume > 0) playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, volume, 0.6f);
    }

    private void say(String line) {
        Component message = Component.translatable("apoc_ark.boat." + line);
        Stream.concat(aboard.stream(), BoatSeat.sitting(this).stream()).distinct().forEach(e -> {
            if (e instanceof ServerPlayer player) player.displayClientMessage(message, true);
        });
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
        return !sinking() && speed == 0 && turn == 0 && swell == 0 && !settles && aboard.isEmpty() && helmsman() == null;
    }

    @Nullable ServerPlayer helmsman() {
        BoatSeat seat = seats.get(BoatShape.Place.HELM);
        return seat != null && seat.getFirstPassenger() instanceof ServerPlayer player ? player : null;
    }

    /** {@code who} holds it back, for its next step. */
    void hold(Entity who, float slowed) {
        if (sinking()) return;
        holders.put(who, Mth.clamp(slowed, 0, 1));
        Carrying.hold(who, this);
    }

    /** It is on a chain, for its next step. */
    void moor(Vec3 to, double length) {
        if (!sinking()) moored.add(new Chain(to, length));
    }

    /** One tick on, before anybody in the level moves. */
    void advance(ServerLevel level) {
        Vec3 went = now.minus(prev);
        prev = now;
        clock++;
        left = 1;
        int claws = 0;
        for (var holder : holders.entrySet()) {
            left *= holder.getValue();
            if (holder.getKey() instanceof Enemy) claws++;
        }
        holders.clear();
        chains = List.copyOf(moored);
        moored.clear();
        if (!level.isPositionEntityTicking(blockPosition())) return;
        if (chance < 1) {
            boolean lies = random.nextFloat() < chance && Waters.surface(level, now).isPresent();
            chance = 1;
            if (!lies) {
                discard();
                return;
            }
        }
        if (sinking()) sunk++;
        if (claws > 0) damage(claws / 20f, clock % 40 == 0 ? 0.25f : 0);
        boolean looks = (clock + getId()) % 20 == 0;
        if (looks || seats.isEmpty()) for (BoatShape.Place place : BoatShape.Place.values()) seats.compute(place, (p, seat) -> seat != null && !seat.isRemoved() ? seat : BoatSeat.at(this, p));
        if (!asleep() || looks) sail(level, went);
        if (sunk == LOCKERS) BoatCrate.release(this, level);
        if (sunk >= BREAKS_UP) {
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 100, 1.5, 1, 1.5, 0.1);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), getX(), getY(), getZ(), 80, 1.5, 1, 1.5, 0.2);
            playSound(SoundEvents.WOOD_BREAK, 2, 0.5f);
            discard();
            return;
        }
        if (on(Fixture.ENGINE)) {
            fuel(Hull.burn(fuel, working()));
            if (fuel == 0) {
                set(Fixture.ENGINE, false);
                entityData.set(LABOURS, false);
                Fittings.play(this, Boats.ENGINE_STOP.get(), Fixture.ENGINE, 1, 1);
                say("no_fuel");
            }
        }
        if (!on(Fixture.ENGINE)) quiet = 0;
        else if (--quiet <= 0) {
            quiet = Fittings.HEARD;
            Fittings.heard(this, level);
        }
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

    boolean working() {
        return Math.abs(speed) > 0.01 || labours();
    }

    /** {@code went} is how far the last step took it. */
    private void sail(ServerLevel level, Vec3 went) {
        AABB about = Waters.reach(now).inflate(2);
        if (!level.hasChunksAt(Mth.floor(about.minX), Mth.floor(about.minZ), Mth.floor(about.maxX), Mth.floor(about.maxZ))) {
            speed = turn = 0;
            return;
        }
        ServerPlayer helmsman = sinking() || derelict() ? null : helmsman();
        boolean engine = on(Fixture.ENGINE);
        int ahead = helmsman == null ? 0 : push(helmsman.zza), starboard = helmsman == null || !engine && speed == 0 ? 0 : -push(helmsman.xxa);
        if (ahead != 0 && !engine) {
            ahead = 0;
            if (clock % 20 == 0) helmsman.displayClientMessage(Component.translatable(fuel == 0 ? "apoc_ark.boat.no_fuel" : "apoc_ark.boat.engine_off"), true);
        }
        boolean peopled = helmsman != null || !aboard.isEmpty() || seats.values().stream().anyMatch(Entity::isVehicle);
        speed = Helm.speed(speed, ahead, sinking() ? 1 : left * Hull.pace(hull));
        turn = Helm.turn(turn, starboard, speed);
        swell = Helm.towards(swell, peopled || speed != 0 ? 1 : 0, 1 / SETTLES);

        OptionalDouble surface = sinking() ? OptionalDouble.empty() : Waters.surface(level, now);
        double heave = swell * (0.03 * Math.sin(clock * Mth.TWO_PI / 97) + 0.02 * Math.sin(clock * Mth.TWO_PI / 61));
        // With no water under her she falls until she lies on something.
        double sinks = surface.isPresent() ? surface.getAsDouble() + heave - now.y() : -1, dy = Math.clamp(sinks * 0.15, -0.15, 0.15);
        if (sinking()) dy = -Hull.descent(sunk);
        if (Math.abs(dy) < 1.0E-5) dy = 0;
        settles = dy != 0;
        if (speed == 0 && turn == 0 && dy == 0) {
            entityData.set(LABOURS, ahead != 0 && left < 1);
            return;
        }

        Waters waters = Waters.about(level, this, now);
        double course = Math.toRadians(now.yaw() + turn), dx = -Math.sin(course) * speed, dz = Math.cos(course) * speed;
        Vec3 at = new Vec3(now.x(), now.y(), now.z()), step = new Vec3(dx, dy, dz), let = Chain.let(chains, at, went, step);
        double round = 0;
        if (let != step) {
            // What a chain takes from the step it takes from her way.
            round = Math.toDegrees(Math.atan2(dx * let.z - dz * let.x, dx * let.x + dz * let.z));
            speed = Math.signum(speed) * let.horizontalDistance();
            dx = let.x;
            dz = let.z;
        }
        entityData.set(LABOURS, ahead != 0 && (left < 1 || let != step));
        speed *= Math.pow(BREAKING, waters.breakAt(level, now.moved(dx, dy, dz, turn)));
        BoatDrift drift = new BoatDrift(now, waters.solid());
        BoatDrift.Got got = drift.go(now, dx, dy, dz, turn);
        // Along what is in her way, or shoved off it, she gets no further from what she is chained to either.
        if (!Chain.allow(chains, at, went, got.pose().minus(now))) {
            speed = 0;
            got = drift.go(now, 0, dy, 0, turn);
            if (!Chain.allow(chains, at, went, got.pose().minus(now))) got = drift.go(now, 0, dy, 0, 0);
        }
        now = got.pose();
        if (!got.turned()) turn = 0;
        settles &= got.rose();
        // Aground: the keel is on the bottom, the water lower than it would float.
        if (!got.rose() && sinks < -0.2) speed = Math.abs(speed) < 0.01 ? 0 : speed * 0.8;
        if (got.aside() == 180) {
            damage(Hull.knock(speed), 1);
            speed = 0;
        } else if (got.aside() != 0) {
            // What it runs along takes some of its way, and turns it alongside.
            speed *= Math.cos(Math.toRadians(got.aside()));
            alongside(got.aside());
        }
        // So does a chain she pulls at aslant: round it.
        alongside(round);
        setPos(now.x(), now.y(), now.z());
        setYRot((float) Mth.wrapDegrees(now.yaw()));
    }

    private void alongside(double aside) {
        if (aside != 0 && Math.abs(aside) < 60) turn = Helm.towards(turn, Math.signum(aside) * 0.5, 0.15);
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
        if (!reason.shouldDestroy()) return;
        seats.values().forEach(Entity::discard);
        // What is in the lockers stays where they were.
        if (!level().isClientSide() && sunk < BREAKS_UP) for (Fittings.Locker locker : lockers) Containers.dropContents(level(), BlockPos.containing(locker.at()), locker);
    }

    /** Where it was at {@code time} by its count, for all that anyone could have seen. */
    BoatPose at(double time) {
        return track.empty() || time >= track.newest() ? now : track.at(time);
    }

    // ---- The client's.

    /** What of it moves as it is drawn. */
    public final BoatRig rig = new BoatRig();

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
        rig.tick(this);
    }

    /** Its own word of where it is does ({@link BoatPayloads.At}). */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    @Override
    public AABB getBoundingBoxForCulling() {
        // With her mast and whips over the roof.
        return Waters.reach(now).inflate(1).expandTowards(0, 2.5, 0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 200 * 200;
    }

    // ---- Saved: where it lies, its heading to the full, or who is saved on it would not be where they were; what is on, and what is in the lockers.

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ON, (byte) 0).define(LABOURS, false).define(HULL, 100).define(FUEL, 100).define(DERELICT, false);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        put(new BoatPose(getX(), getY(), getZ(), heading(tag.getDouble("heading"))));
        entityData.set(ON, tag.getByte("on"));
        condition(tag.getFloat("hull"), tag.getInt("fuel"), tag.getBoolean("derelict"));
        sunk = tag.getInt("sunk");
        chance = tag.contains("chance") ? tag.getFloat("chance") : 1;
        if (sinking()) speed = tag.getDouble("speed");
        for (Fittings.Locker locker : lockers) ContainerHelper.loadAllItems(tag.getCompound(locker.fixture.key()), locker.getItems(), registryAccess());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putDouble("heading", now.yaw());
        tag.putByte("on", entityData.get(ON));
        tag.putFloat("hull", hull);
        tag.putInt("fuel", fuel);
        tag.putBoolean("derelict", derelict());
        tag.putInt("sunk", sunk);
        if (chance < 1) tag.putFloat("chance", chance);
        if (sinking()) tag.putDouble("speed", speed);
        for (Fittings.Locker locker : lockers) tag.put(locker.fixture.key(), ContainerHelper.saveAllItems(new CompoundTag(), locker.getItems(), registryAccess()));
    }

    /** Its seats, once it has ticked. */
    public List<BoatSeat> seats() {
        return new ArrayList<>(seats.values());
    }
}
