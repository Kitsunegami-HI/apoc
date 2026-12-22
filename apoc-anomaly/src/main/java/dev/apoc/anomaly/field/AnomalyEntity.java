package dev.apoc.anomaly.field;

import dev.apoc.anomaly.AnomalyTags;
import dev.apoc.anomaly.marker.AnomalyMarkerBlockEntity;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;

/**
 * One anomaly, of any kind ({@link AnomalyKind}): something that is there only to be felt. It cannot be hit, pushed, seen
 * by a crosshair or walked against, breaks no block, and does not draw anything by itself but through its kind's look on
 * each client. What it does is its kind's {@link Behaviour}; this keeps what all of them have: where it is, what it takes
 * up, whether it is calm, going off or spent, and that nothing happens with no player about.
 *
 * <p>Those of a building come and go with its marker ({@link AnomalyMarkerBlockEntity}) and are not saved; one summoned
 * ({@code /summon apoc_anomaly:anomaly ~ ~ ~ {Kind:"apoc_anomaly:crusher"}}) is.
 */
public final class AnomalyEntity extends Entity implements IEntityWithComplexSpawn {
    /** What it is doing. */
    public enum Phase { CALM, DISCHARGING, SPENT }

    /** With no player this near nothing happens in it, in blocks. */
    public static final double WATCHED = 64;
    /** One that is spent for no longer than this, in ticks, is as good as calm to whoever means to walk through. */
    public static final int SOON = 60;
    private static final int LOOK = 10;
    /** By how many ticks at most a client's clock is set right; more is another time altogether. */
    private static final int RIGHTED = 20;

    private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(AnomalyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> PLACEMENT = SynchedEntityData.defineId(AnomalyEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(AnomalyEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Long> SINCE = SynchedEntityData.defineId(AnomalyEntity.class, EntityDataSerializers.LONG);

    private @Nullable AnomalyKind kind;
    private @Nullable Placement placement;
    private @Nullable Object memory;
    private @Nullable Vec3 home;
    private @Nullable AnomalyMarkerBlockEntity marker;
    private boolean watched;
    /** On a client: when it last moved, and how far from where the clock has it that left it. */
    private long clock;
    private Vec3 behind = Vec3.ZERO;

    public AnomalyEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    /** One of {@code kind} at {@code at}, not in the level yet; {@code marker}'s, if it brings it. */
    public static AnomalyEntity of(ServerLevel level, ResourceLocation kind, Vec3 at, Placement placement, @Nullable AnomalyMarkerBlockEntity marker) {
        AnomalyEntity one = new AnomalyEntity(Anomalies.ENTITY.get(), level);
        one.setPos(at);
        one.marker = marker;
        one.entityData.set(KIND, kind.toString());
        one.entityData.set(PLACEMENT, placement.save());
        return one;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, "");
        builder.define(PLACEMENT, new CompoundTag());
        builder.define(PHASE, (byte) 0);
        builder.define(SINCE, 0L);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> changed) {
        super.onSyncedDataUpdated(changed);
        if (KIND.equals(changed)) kind = null;
        if (PLACEMENT.equals(changed)) placement = null;
    }

    // ---- What it is.

    /** Its kind; null for one that the data packs do not have. */
    public @Nullable AnomalyKind kind() {
        if (kind == null) {
            ResourceLocation id = ResourceLocation.tryParse(entityData.get(KIND));
            kind = id == null || entityData.get(KIND).isEmpty() ? null : level().registryAccess().registryOrThrow(AnomalyKind.KEY).get(id);
        }
        return kind;
    }

    /** Its kind's name. */
    public String kindId() {
        return entityData.get(KIND);
    }

    public Placement placement() {
        if (placement == null) placement = Placement.load(entityData.get(PLACEMENT));
        return placement;
    }

    /** What it takes up, with what its marker says of it. */
    public Shape shape() {
        AnomalyKind k = kind();
        return (k == null ? new Shape(Shape.Form.BALL, 1, 1) : k.shape()).with(placement().radius(), placement().height());
    }

    /** Where it was put: for one that moves ({@link Behaviour#at}), and is elsewhere by now. The same on both sides. */
    public Vec3 home() {
        return home == null ? position() : home;
    }

    private AABB area() {
        return placement().area().orElseGet(() -> new AABB(blockPosition()));
    }

    /** The box it is in. */
    public AABB bounds() {
        return shape().bounds(position(), area());
    }

    /** Its middle; for one that is a ball, where it is. */
    public Vec3 middle() {
        return shape().middle(position(), area());
    }

    /** Its middle as it is drawn. */
    public Vec3 middle(float partialTick) {
        return shape().middle(getPosition(partialTick), area());
    }

    /** How far {@code p} is outside it: 0 in it. */
    public double outside(Vec3 p) {
        return shape().outside(position(), area(), p);
    }

    public boolean touches(Entity e) {
        return shape().touches(position(), area(), e.getBoundingBox());
    }

    // ---- What it is doing.

    /** Whether a player is about ({@link #WATCHED}), as of the last half second; on the server. For what a {@link Behaviour} is told of outside its own ticks. */
    public boolean watched() {
        return watched;
    }

    public Phase phase() {
        return Phase.values()[Math.clamp(entityData.get(PHASE), 0, Phase.values().length - 1)];
    }

    /** Ticks since it began to do what it does now. */
    public long age() {
        return Math.max(0, level().getGameTime() - entityData.get(SINCE));
    }

    /** How many ticks it is spent for yet: 0 if it is not. */
    public long spentFor() {
        AnomalyKind k = kind();
        return k == null || phase() != Phase.SPENT ? 0 : Math.max(0, k.recover() - age());
    }

    /**
     * Whether it does anything at all to who is in it: it is of a kind there is, is not spent, and a player is about
     * ({@link #WATCHED}). For what is not done from here but as each of them ticks, on either side.
     */
    public boolean awake() {
        return watched && phase() != Phase.SPENT && kind() != null;
    }

    private void go(Phase phase) {
        entityData.set(PHASE, (byte) phase.ordinal());
        entityData.set(SINCE, level().getGameTime());
    }

    /**
     * Sets it off, if it is calm. For a {@link Behaviour} that is set off by more than what is in it, and for relics that
     * rouse anomalies.
     */
    public boolean goOff() {
        AnomalyKind k = kind();
        if (k == null || phase() != Phase.CALM || !(level() instanceof ServerLevel server)) return false;
        go(Phase.DISCHARGING);
        // At once, not in a tick: what is in it may be out of it by then.
        if (k.discharge() > 0) k.behaviour().discharging(this, server, 0);
        else over(k, server);
        return true;
    }

    private void over(AnomalyKind k, ServerLevel level) {
        k.behaviour().over(this, level);
        if (!k.behaviour().remembers()) memory = null;
        go(k.recover() > 0 ? Phase.SPENT : Phase.CALM);
    }

    /** What its behaviour has to remember of this one, until it is spent or for good ({@link Behaviour#remembers}); made with {@code fresh} the first time. Not saved. */
    @SuppressWarnings("unchecked")
    public <T> T memory(Supplier<T> fresh) {
        if (memory == null) memory = fresh.get();
        return (T) memory;
    }

    /**
     * Whether it feels {@code e} at all: whoever lives and is not looking on (as a spectator), and what is thrown to try it
     * ({@code #apoc_anomaly:sets_off}); nothing of {@code #apoc_anomaly:unfelt}. Bodies, dropped items and bullets it does not.
     */
    public static boolean feels(Entity e) {
        if (e.isRemoved() || e.isSpectator() || e.getType().is(AnomalyTags.UNFELT)) return false;
        return e instanceof LivingEntity living ? !living.isDeadOrDying() : e.getType().is(AnomalyTags.SETS_OFF);
    }

    /** All it feels within {@code more} blocks of it; with 0, in it. */
    public List<Entity> felt(double more) {
        return level().getEntities(this, bounds().inflate(more), e -> feels(e) && (more > 0 ? outside(e.getBoundingBox().getCenter()) <= more || touches(e) : touches(e)));
    }

    /** All in it of which {@code which} holds, felt or not: for one that has to do with dropped items or bullets. */
    public List<Entity> inside(Predicate<Entity> which) {
        return level().getEntities(this, bounds(), e -> !e.isSpectator() && touches(e) && which.test(e));
    }

    @Override
    public void tick() {
        About.here(this);
        AnomalyKind k = kind();
        if (k != null) moveAlong(k);
        if (tickCount % LOOK == 1) watched = level().hasNearbyAlivePlayer(getX(), getY(), getZ(), WATCHED);
        if (!(level() instanceof ServerLevel server)) {
            if (k != null) k.behaviour().clientTick(this);
            return;
        }
        if (k == null || marker != null && marker.isRemoved()) {
            discard();
            return;
        }
        if (!watched) return;
        k.behaviour().tick(this, server);
        switch (phase()) {
            case CALM -> {
                List<Entity> inside = felt(0);
                if (!inside.isEmpty() && k.behaviour().within(this, server, inside)) goOff();
            }
            case DISCHARGING -> {
                int tick = (int) Math.min(age(), Integer.MAX_VALUE);
                if (tick >= k.discharge()) over(k, server);
                else if (tick > 0) k.behaviour().discharging(this, server, tick);
            }
            case SPENT -> {
                long left = spentFor();
                if (left == 0) go(Phase.CALM);
                else if (left <= SOON && left % 20 == 0 && k.behaviour().harms()) warn(server);
            }
        }
    }

    /** Those who know it for what it is, and are in it, walk out before it is itself again. */
    private void warn(ServerLevel level) {
        for (Entity e : felt(0)) {
            // All the way there, not to within a block of it, which is at its edge yet.
            if (e instanceof Mob mob && AnomalyTags.wary(mob)) Edge.of(level, this, mob, mob.position())
                    .ifPresent(at -> mob.getNavigation().moveTo(mob.getNavigation().createPath(BlockPos.containing(at), 0), 1.2));
        }
    }

    private void moveAlong(AnomalyKind k) {
        long now = level().getGameTime();
        Vec3 at = k.behaviour().at(this, now);
        if (at == null) return;
        if (home == null) home = position();
        if (level().isClientSide()) {
            // Once a second the server sets a client's clock right, a tick or so on or back: made up for little by little, or it would be seen to twitch.
            long due = clock + 1;
            if (now != due && Math.abs(now - due) <= RIGHTED) behind = behind.add(k.behaviour().at(this, due)).subtract(at);
            behind = behind.scale(0.8);
            clock = now;
            at = at.add(behind);
        }
        setPos(at);
        // From where it was put to where it goes it does not fly: it is there.
        if (tickCount <= 1) setOldPosAndRot();
    }

    /** Where it was put is not to be told from where it is, for one a client comes upon as it moves. */
    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeVec3(home());
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        home = buffer.readVec3();
    }

    /** One that goes by the clock is where the clock says on every client, not where the server last said. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        AnomalyKind k = kind();
        if (k == null || k.behaviour().at(this, level().getGameTime()) == null) super.lerpTo(x, y, z, yRot, xRot, steps);
    }

    // ---- Only there to be felt.

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128 * 128;
    }

    @Override
    protected void checkInsideBlocks() {}

    @Override
    public BlockPos blockPosition() {
        return BlockPos.containing(position());
    }

    /** Its marker's comes again with it. */
    @Override
    public boolean shouldBeSaved() {
        return marker == null && super.shouldBeSaved();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putString("Kind", entityData.get(KIND));
        tag.put("Placement", entityData.get(PLACEMENT));
        tag.putByte("Phase", entityData.get(PHASE));
        tag.putLong("Since", entityData.get(SINCE));
        if (home != null) Vec3.CODEC.encodeStart(NbtOps.INSTANCE, home).result().ifPresent(at -> tag.put("Home", at));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(KIND, tag.getString("Kind"));
        entityData.set(PLACEMENT, tag.getCompound("Placement"));
        entityData.set(PHASE, tag.getByte("Phase"));
        if (tag.contains("Since", Tag.TAG_ANY_NUMERIC)) entityData.set(SINCE, tag.getLong("Since"));
        home = tag.contains("Home") ? Vec3.CODEC.parse(NbtOps.INSTANCE, tag.get("Home")).result().orElse(null) : null;
    }
}
