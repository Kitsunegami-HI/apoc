package dev.apoc.mobs.crow;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.mobs.ApocMobs;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Marks the place over which a flock of crows circles: one invisible entity for all of them, in nobody's cap, saved with the
 * world. The birds are no entities: each client draws them out of the time and the seed ({@link Ring}), alike for all, and
 * makes their noise; nobody can touch them.
 *
 * <p>Set down with {@code /summon apoc_mobs:crow_flock ~ ~ ~ {height: 28f, count: 60}}, {@code /apoc_mobs crows flock}, in a
 * structure's template with the same data, by a file ({@link FlockPlaces}) or from code with {@link #place}.
 */
public class CrowFlock extends Entity {
    /** More than this are no longer cheap. */
    public static final int MOST = 200;

    /**
     * What a flock is like; every field may be left out.
     *
     * @param height blocks over the marker
     * @param radius blocks: no bird is further out
     * @param count  how many birds
     * @param spread blocks: how far over and under that height they are
     * @param speed  blocks a tick, about (a crow makes 0.3 to 0.5)
     * @param always there at night too
     */
    public record Settings(float height, float radius, int count, float spread, float speed, boolean always) {
        public static final Settings USUAL = new Settings(28, 22, 40, 6, 0.36F, false);
        public static final MapCodec<Settings> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(-64, 256).optionalFieldOf("height", USUAL.height).forGetter(Settings::height),
                Codec.floatRange(4, 128).optionalFieldOf("radius", USUAL.radius).forGetter(Settings::radius),
                Codec.intRange(1, MOST).optionalFieldOf("count", USUAL.count).forGetter(Settings::count),
                Codec.floatRange(0, 64).optionalFieldOf("spread", USUAL.spread).forGetter(Settings::spread),
                Codec.floatRange(0.05F, 1.5F).optionalFieldOf("speed", USUAL.speed).forGetter(Settings::speed),
                Codec.BOOL.optionalFieldOf("always", USUAL.always).forGetter(Settings::always)
        ).apply(i, Settings::new));

        public Settings with(float height, float radius, int count) {
            return new Settings(height, radius, count, spread, speed, always);
        }
    }

    private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> COUNT = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SPREAD = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> ALWAYS = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> SEED = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.INT);
    /** The game time of the last shot under them. */
    private static final EntityDataAccessor<Long> STARTLED = SynchedEntityData.defineId(CrowFlock.class, EntityDataSerializers.LONG);
    /** Ticks they fly from a shot before they begin to gather. */
    private static final int BURST = 120;
    /** How often one that is to clear the roofs looks how high they are, and over what is thought clear. */
    private static final int LOOKS = 60, CLEAR = 5;

    /** Those in clients' levels: what draws them asks here. */
    private static final List<CrowFlock> SEEN = new CopyOnWriteArrayList<>();
    /** Those in the server's. */
    private static final Set<CrowFlock> HERE = Collections.newSetFromMap(new WeakHashMap<>());

    /** To go up over the roofs and trees as the land round it is made. */
    private boolean clears;
    private float fright, frightO;
    private @Nullable Ring ring;

    public CrowFlock(EntityType<? extends CrowFlock> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true;
    }

    /**
     * Puts a flock over {@code at}; from world generation too, inside the chunk being made. With {@code clears} it goes up by
     * itself till no roof and no tree under it is in its way.
     *
     * @param seed which flock it is: the same seed, the same birds on the same ways
     */
    public static @Nullable CrowFlock place(ServerLevelAccessor level, Vec3 at, Settings settings, int seed, boolean clears) {
        CrowFlock flock = Crows.FLOCK.get().create(level.getLevel());
        if (flock == null) return null;
        flock.setPos(at);
        flock.settings(settings);
        flock.seed(seed);
        flock.clears = clears;
        return level.addFreshEntity(flock) ? flock : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        Settings s = Settings.USUAL;
        builder.define(HEIGHT, s.height).define(RADIUS, s.radius).define(COUNT, s.count).define(SPREAD, s.spread).define(SPEED, s.speed)
                .define(ALWAYS, s.always).define(SEED, 0).define(STARTLED, Long.MIN_VALUE);
    }

    public Settings settings() {
        return new Settings(entityData.get(HEIGHT), entityData.get(RADIUS), entityData.get(COUNT), entityData.get(SPREAD), entityData.get(SPEED), entityData.get(ALWAYS));
    }

    public void settings(Settings s) {
        entityData.set(HEIGHT, s.height);
        entityData.set(RADIUS, s.radius);
        entityData.set(COUNT, s.count);
        entityData.set(SPREAD, s.spread);
        entityData.set(SPEED, s.speed);
        entityData.set(ALWAYS, s.always);
    }

    public int seed() {
        return entityData.get(SEED);
    }

    public void seed(int seed) {
        entityData.set(SEED, seed);
    }

    /** The game time of the last shot under them; far back if there was none. */
    public long startled() {
        return entityData.get(STARTLED);
    }

    public Ring ring() {
        if (ring == null) {
            Settings s = settings();
            ring = new Ring(s.height, s.radius, s.spread, s.speed, seed());
        }
        return ring;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        ring = null;
    }

    /** How far they are burst apart, 0 to 1. Client side. */
    public float fright(float partial) {
        return Mth.lerp(partial, frightO, fright);
    }

    /** Where the birds may be, all of them: what is drawn is cut by this. */
    public AABB air() {
        Settings s = settings();
        double wide = s.radius * 2.6 + 2;
        return new AABB(getX() - wide, getY() - 6, getZ() - wide, getX() + wide, getY() + Math.max(0, s.height) + s.spread + 14, getZ() + wide);
    }

    @Override
    public void tick() {
        // Not the base: it stands in no fluid, falls nowhere and burns never.
        if (level().isClientSide()) {
            long since = level().getGameTime() - startled();
            frightO = fright;
            boolean bursts = startled() != Long.MIN_VALUE && since >= 0 && since < BURST;
            fright += ((bursts ? 1 : 0) - fright) * (bursts ? 0.09F : 0.006F);
            if (fright < 0.002F && !bursts) fright = 0;
        } else if (clears && tickCount % LOOKS == 1) {
            clear((ServerLevel) level());
        }
    }

    /** Goes up over what stands under it, if that is higher than it was thought; done once all the land there is made. */
    private void clear(ServerLevel level) {
        Settings s = settings();
        int highest = Integer.MIN_VALUE;
        boolean all = true;
        for (int i = 0; i <= 8; i++) for (int k = 0; k <= 8; k++) {
            double dx = (i / 4.0 - 1) * s.radius, dz = (k / 4.0 - 1) * s.radius;
            if (dx * dx + dz * dz > s.radius * s.radius) continue;
            int y = Perches.surface(level, Mth.floor(getX() + dx), Mth.floor(getZ() + dz));
            if (y == Integer.MIN_VALUE) all = false;
            else highest = Math.max(highest, y);
        }
        if (highest != Integer.MIN_VALUE) {
            float height = (float) (highest + CLEAR + s.spread - getY());
            if (height > s.height) entityData.set(HEIGHT, height);
        }
        clears = !all;
    }

    /** A shot at {@code at}, heard {@code reach} blocks off: those flocks over it burst apart. */
    static void startle(ServerLevel level, Vec3 at, double reach) {
        for (CrowFlock f : HERE) {
            if (f.level() != level || f.isRemoved()) continue;
            double dx = f.getX() - at.x, dz = f.getZ() - at.z, far = reach + f.settings().radius;
            // They are still about it for a while; then the next.
            if (dx * dx + dz * dz <= far * far && (f.startled() == Long.MIN_VALUE || level.getGameTime() - f.startled() > BURST / 2)) f.entityData.set(STARTLED, level.getGameTime());
        }
    }

    /** The flocks of the client's {@code level}, none for null; those of a level it has left, which nobody takes out of that, are forgotten. */
    public static List<CrowFlock> seen(@Nullable Level level) {
        SEEN.removeIf(f -> f.isRemoved() || f.level() != level);
        return SEEN;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide()) SEEN.add(this);
        else HERE.add(this);
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (level().isClientSide()) SEEN.removeIf(f -> f == this);
        else HERE.remove(this);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        // What is not written, or makes no sense, is as usual.
        Settings.CODEC.codec().parse(NbtOps.INSTANCE, tag).resultOrPartial(e -> ApocMobs.LOG.warn("A crow flock at {} is not as it says: {}", blockPosition(), e)).ifPresent(this::settings);
        seed(tag.contains("seed") ? tag.getInt("seed") : random.nextInt());
        clears = tag.getBoolean("clears");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        Settings.CODEC.codec().encodeStart(NbtOps.INSTANCE, settings()).result().ifPresent(t -> tag.merge((CompoundTag) t));
        // Codecs leave out what is as usual; what is usual may change.
        Settings s = settings();
        tag.putFloat("height", s.height);
        tag.putFloat("radius", s.radius);
        tag.putInt("count", s.count);
        tag.putInt("seed", seed());
        if (clears) tag.putBoolean("clears", true);
    }

    // ---- nobody can touch it ----------------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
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
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSqr) {
        return true;
    }
}
