package dev.apoc.ark.ferry;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The ferry at a pad. Nothing breaks it or rides it, and it is never saved. On the server it stays in the middle of the
 * pad it serves, and {@link Ferries} puts it there and takes it away; the clients fly it from there
 * ({@link FerryFlight}). In itself it is only something to look at: while it stands, people walk into it by
 * {@link FerryHull}.
 */
public final class Ferry extends Entity {
    private static final EntityDataAccessor<Long> SET_OUT = SynchedEntityData.defineId(Ferry.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DOWN = SynchedEntityData.defineId(Ferry.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> OPENS = SynchedEntityData.defineId(Ferry.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> LEAVES = SynchedEntityData.defineId(Ferry.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> LIFTS_OFF = SynchedEntityData.defineId(Ferry.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> TURNS = SynchedEntityData.defineId(Ferry.class, EntityDataSerializers.BOOLEAN);
    /** How low over the pad it stirs up dust. */
    private static final double DUST_BELOW = 10;
    /** A client's clock that is this many ticks off is set right at once; less, bit by bit. */
    private static final double CLOCK_OFF = 20;

    /** On the server: its pieces ({@link FerryHull}). */
    private final FerryHull[] hull = new FerryHull[FerryHull.COUNT];

    /** On a client: the middle of its pad's floor, and the time its picture shows, now and the tick before. */
    private @Nullable Vec3 pad;
    private double clock = Double.NaN, clockBefore;

    public Ferry(EntityType<? extends Ferry> type, Level level) {
        super(type, level);
        noPhysics = true;
        setInvulnerable(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SET_OUT, 0L).define(DOWN, 0L).define(OPENS, 0L).define(LEAVES, FerryFlight.STAYS).define(LIFTS_OFF, FerryFlight.STAYS).define(TURNS, false);
    }

    public FerryFlight flight() {
        return new FerryFlight(entityData.get(SET_OUT), entityData.get(DOWN), entityData.get(OPENS), entityData.get(LEAVES), entityData.get(LIFTS_OFF), entityData.get(TURNS));
    }

    void fly(FerryFlight flight) {
        entityData.set(SET_OUT, flight.setOut());
        entityData.set(DOWN, flight.down());
        entityData.set(OPENS, flight.opens());
        entityData.set(LEAVES, flight.leaves());
        entityData.set(LIFTS_OFF, flight.liftsOff());
        entityData.set(TURNS, flight.turns());
    }

    /** On a client: the middle of its pad's floor. */
    public Vec3 pad() {
        return pad == null ? position() : pad;
    }

    /** On a client: the game time its picture shows, {@code partialTick} of the way through this tick. */
    public double time(float partialTick) {
        return Double.isNaN(clock) ? level().getGameTime() : Mth.lerp(partialTick, clockBefore, clock);
    }

    /** Whether it stands on its pad, for people to walk in and out of. */
    boolean stands() {
        return flight().stands(now());
    }

    /** Whether its doors are shut, or nearly. */
    boolean shut() {
        return flight().doorsShut(now());
    }

    /** Whether it stands and has not begun to leave: people sit down and get up as they like. */
    boolean stays() {
        return stands() && now() < flight().leaves();
    }

    /** Whether {@code who} is in its cabin, as it stands on its pad: their feet are. */
    boolean inside(Entity who) {
        return who.level() == level() && FerryHull.inside(who.position(), BlockPos.containing(pad()).below(), getDirection());
    }

    private double now() {
        return level().isClientSide() ? time(1) : level().getGameTime();
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            keepHull();
            if (stands()) level().getEntities(this, getBoundingBox(), Ferry::lifts).forEach(this::lift);
            return;
        }
        // The server sets a client's game time right once a second, by a tick or so: followed to the letter, the ferry
        // would jerk each time.
        double now = level().getGameTime();
        if (Double.isNaN(clock) || Math.abs(now - clock - 1) > CLOCK_OFF) clock = clockBefore = now;
        else {
            clockBefore = clock;
            clock += 1 + Mth.clamp((now - clock - 1) * 0.1, -0.1, 0.1);
        }
        FerryFlight flight = flight();
        place(flight.at(clock));
        noises(flight);
        dust(flight.at(clock));
        if (stands()) level().players().stream().filter(Player::isLocalPlayer).forEach(this::lift);
    }

    /** On the server: sees that it has all its pieces. */
    void keepHull() {
        FerryHull.keep(this, hull);
    }

    /**
     * {@code who} stands on the floor if they are where that is: it came down round them, or was seen too late. A client
     * does so with the player it moves, the server with mobs and what lies about ({@link #lifts}).
     */
    public void lift(Entity who) {
        if (who.isSpectator() || who.isPassenger()) return;
        for (AABB floor : FerryHull.floors(this)) {
            if (floor.deflate(0.05).intersects(who.getBoundingBox())) who.setPos(who.getX(), floor.maxY, who.getZ());
        }
    }

    private static boolean lifts(Entity who) {
        return (who instanceof LivingEntity || who instanceof ItemEntity) && FerryHull.movesItself(who);
    }

    /** On a client: puts it where {@code pose} says. */
    private void place(FerryFlight.Pose pose) {
        if (pad == null) return;
        Vec3 at = pad.add(Vec3.directionFromRotation(0, getYRot()).scale(pose.on())).add(0, pose.up(), 0);
        setPos(at);
    }

    /** The landing gear, the doors and the burst of thrust at liftoff. */
    private void noises(FerryFlight flight) {
        boolean flewIn = flight.down() > flight.setOut() && flight.leaves() >= flight.down();
        if (flewIn && passed(flight.down())) play(Ferries.TOUCHDOWN.get(), 1, 1);
        if (flight.opens() < flight.leaves() && passed(flight.opens())) play(SoundEvents.IRON_DOOR_OPEN, 2, 0.5f);
        if (flight.leaves() != FerryFlight.STAYS && flight.leaves() >= flight.down()) {
            if (passed(flight.leaves())) play(SoundEvents.IRON_DOOR_CLOSE, 2, 0.5f);
            if (passed(flight.liftsOff())) play(Ferries.LIFTOFF.get(), 1, 1);
        }
    }

    /** Whether the client's clock has just passed {@code time}. */
    private boolean passed(long time) {
        return clockBefore < time && clock >= time;
    }

    private void play(SoundEvent sound, float volume, float pitch) {
        level().playLocalSound(getX(), getY(), getZ(), sound, SoundSource.NEUTRAL, volume, pitch, false);
    }

    /** What its thrusters blow off the pad, the more the lower it hangs. */
    private void dust(FerryFlight.Pose pose) {
        if (pad == null || pose.up() > DUST_BELOW || pose.thrust() < 0.5f) return;
        int much = (int) Math.ceil(8 * (1 - Math.max(0, pose.up()) / DUST_BELOW));
        for (int i = 0; i < much; i++) {
            float angle = random.nextFloat() * Mth.TWO_PI;
            double dx = Mth.cos(angle), dz = Mth.sin(angle), r = 1.5 + 2.5 * random.nextDouble();
            double x = pad.x + dx * r, z = pad.z + dz * r;
            double speed = 0.2 + 0.25 * random.nextDouble();
            BlockState floor = level().getBlockState(BlockPos.containing(x, pad.y - 0.5, z));
            if (floor.isAir()) continue;
            level().addParticle(ParticleTypes.POOF, x, pad.y + 0.1, z, dx * speed, 0.03, dz * speed);
            level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, floor), x, pad.y + 0.1, z, dx * speed * 8, 0.1, dz * speed * 8);
        }
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        pad = position();
    }

    @Override
    public void onSyncedDataUpdated(List<SynchedEntityData.DataValue<?>> values) {
        super.onSyncedDataUpdated(values);
        // The first time, before it is drawn: it is not on the pad.
        if (!level().isClientSide() || !Double.isNaN(clock)) return;
        place(flight().at(level().getGameTime()));
        setOldPosAndRot();
    }

    /** Where the server has it is only its pad: the client knows better. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    /** With the light under it. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(2).expandTowards(0, -16, 0);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }
}
