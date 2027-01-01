package dev.apoc.ark.boat;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.boat.BoatShape.Fixture;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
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
public final class CabinBoat extends Deck {
    /** How much of the engine's way is lost to each piece of thin ice. */
    private static final double BREAKING = 0.97;
    /** Ticks for the swell to have her as people come aboard, and to let her be once they left. */
    private static final double SETTLES = 40;
    /** Ticks after she is lost until the lockers come up and until she breaks up. */
    private static final int LOCKERS = 60, BREAKS_UP = 300;

    public CabinBoat(EntityType<?> type, Level level) {
        super(type, level);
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

    @Override
    protected List<AABB> solid() {
        return solid(false);
    }

    @Override
    protected boolean far(Vec3 local, double reach) {
        return BoatShape.far(local, reach);
    }

    @Override
    protected boolean within(Vec3 local) {
        return BoatShape.COLUMN.contains(local) || BoatShape.LADDER.contains(local);
    }

    @Override
    protected List<AABB> shell() {
        return BoatShape.HULL;
    }

    @Override
    protected double floor() {
        return BoatShape.DECK;
    }

    @Override
    protected boolean ladder(Vec3 local) {
        return BoatShape.LADDER.contains(local);
    }

    @Override
    protected AABB roofed() {
        return BoatShape.ROOFED;
    }

    @Override
    protected Vec3 along(AABB box, Vec3 whole, Vec3 v) {
        return BoatShape.within(box, whole) ? BoatShape.along(box, v) : v;
    }

    @Override
    protected Vec3 slide(AABB box, Vec3 whole, Vec3 v, double step, boolean onGround) {
        return BoatShape.within(box, whole) ? BoatShape.slide(solid(true), box, v, step, onGround) : super.slide(box, whole, v, step, onGround);
    }

    @Override
    protected boolean free(BoatPose pose) {
        return new BoatDrift(prev, Waters.about(level(), this, prev).solid()).free(pose);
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

    @Override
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
        List<Deck> all = decks(level);
        return all.isEmpty() ? List.of() : all.stream().filter(CabinBoat.class::isInstance).map(CabinBoat.class::cast).toList();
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

    @Override
    public void onAddedToLevel() {
        if (track.empty()) {
            double was = speed;
            put(new BoatPose(getX(), getY(), getZ(), heading(now.yaw())));
            speed = was;
        }
        super.onAddedToLevel();
    }

    @Override
    public void put(BoatPose pose) {
        super.put(pose);
        speed = turn = 0;
    }

    // ---- The server's.

    /** Who has said since its last step that they hold it, and what they leave it of its pace; and the chains it was said to be on. */
    private final Map<Entity, Float> holders = new HashMap<>();
    private final List<Chain> moored = new ArrayList<>();
    /** What all of them leave it for this step, and the chains it is on. */
    private double left = 1;
    private List<Chain> chains = List.of();
    private final Map<BoatShape.Place, BoatSeat> seats = new EnumMap<>(BoatShape.Place.class);
    private double speed, turn;
    /** How far the swell has it, from 0 to 1. */
    private double swell;
    /** Whether it still rises or sinks to where the water has it. */
    private boolean settles;
    /** Ticks until the engine is next heard. */
    private int quiet;
    private float hull = Hull.WHOLE;
    private int fuel = tank();
    private int sunk;
    /** How likely one that came with a structure is there at all: settled once she first ticks, and only where there is water. */
    private float chance = 1;
    final List<Fittings.Locker> lockers = List.of(new Fittings.Locker(this, Fixture.LOCKER_LIFESAVING), new Fittings.Locker(this, Fixture.LOCKER_TOOLS));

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

    @Override
    protected void advance(ServerLevel level) {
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
        tell();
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
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!reason.shouldDestroy()) return;
        seats.values().forEach(Entity::discard);
        // What is in the lockers stays where they were.
        if (!level().isClientSide() && sunk < BREAKS_UP) for (Fittings.Locker locker : lockers) Containers.dropContents(level(), BlockPos.containing(locker.at()), locker);
    }

    // ---- The client's.

    /** What of it moves as it is drawn. */
    public final BoatRig rig = new BoatRig();

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            listed();
            return;
        }
        shown();
        rig.tick(this);
    }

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
