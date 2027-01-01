package dev.apoc.mobs.horde;

import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Strain;
import dev.apoc.mobs.threat.Peril;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A horde too great to be anybody in particular: up to {@link #MOST} of them about its middle, which goes after the players.
 * There is one entity of it, its middle; {@link Tide} says where each of them is, and here is only who of them is gone.
 * Those in front turn real as the {@link Horde} has room for more; a shot or a blast fells the others where they stand.
 */
public final class HordeSea extends Entity {
    /** So many of them there are at most, and from how many a horde is one. */
    public static final int MOST = 6000, LEAST = 200;
    /** For how long they are seen to go, in ticks. */
    public static final int LEAVES = 200;
    private static final EntityDataAccessor<CompoundTag> SHAPE = SynchedEntityData.defineId(HordeSea.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> GONE = SynchedEntityData.defineId(HordeSea.class, EntityDataSerializers.COMPOUND_TAG);

    private @Nullable Tide tide;
    /** Those of each look, by chance. */
    private final ResourceLocation[] looks = new ResourceLocation[64];
    /** How many there were in all once each lot of them had set out, and when that was. */
    private int[] until = {};
    private long[] since = {};
    private long leftAt;
    private boolean running;
    private BitSet gone = new BitSet(), fell = new BitSet();
    private int lost;
    private boolean changed;
    /** Server side: where they can have come to, and when that was looked at. */
    private @Nullable Footing footing;
    private long looked = Long.MIN_VALUE;
    /** Client side: who fell since it last heard, and where the middle is heading. */
    public @Nullable IntConsumer onFall;
    private @Nullable Vec3 heading;

    public HordeSea(EntityType<? extends HordeSea> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true;
    }

    static @Nullable HordeSea place(ServerLevel level, Vec3 middle, int count, int seed, double side) {
        return place(level, middle, count, seed, side, 0);
    }

    /** @param since for how many ticks they have been on their way already */
    public static @Nullable HordeSea place(ServerLevel level, Vec3 middle, int count, int seed, double side, int since) {
        HordeSea sea = InfectedTypes.HORDE_SEA.get().create(level);
        if (sea == null) return null;
        sea.setPos(middle);
        float peril = Peril.at(level, BlockPos.containing(middle));
        CompoundTag shape = new CompoundTag();
        shape.putInt("seed", seed);
        shape.putFloat("side", (float) side);
        // The further out, the more of the way round.
        shape.putFloat("arc", Mth.TWO_PI * Mth.clamp(0.3F + 0.8F * peril, 0, 1));
        shape.putFloat("pace", Tide.PACE * (float) Peril.times(peril, MobsConfig.farPace()) * (peril >= 0.5F ? 1.7F : 1));
        shape.putBoolean("run", peril >= 0.5F);
        shape.putIntArray("until", new int[] {Math.min(count, MOST)});
        shape.putLongArray("since", new long[] {level.getGameTime() - since});
        List<ResourceLocation> palette = new ArrayList<>();
        byte[] samples = new byte[sea.looks.length];
        RandomSource random = RandomSource.create(seed);
        var biome = level.getBiome(BlockPos.containing(middle));
        for (int i = 0; i < samples.length; i++) {
            ResourceLocation look = Strain.draw(InfectedTypes.SHAMBLER.get(), biome, random);
            if (look == null) continue;
            if (!palette.contains(look)) {
                palette.add(look);
                shape.putString("look" + palette.size(), look.toString());
            }
            samples[i] = (byte) (palette.indexOf(look) + 1);
        }
        shape.putByteArray("looks", samples);
        sea.entityData.set(SHAPE, shape);
        return level.addFreshEntity(sea) ? sea : null;
    }

    /** So many more come, behind those there are. */
    void swell(int count) {
        int more = Math.min(count, MOST - left());
        if (more <= 0) return;
        CompoundTag shape = entityData.get(SHAPE).copy();
        // The lots that are all in place need no clock of their own any more.
        int from = Math.max(0, until.length - 7);
        int[] all = java.util.Arrays.copyOfRange(until, from, until.length + 1);
        long[] when = java.util.Arrays.copyOfRange(since, from, since.length + 1);
        all[all.length - 1] = count() + more;
        when[when.length - 1] = level().getGameTime();
        shape.putIntArray("until", all);
        shape.putLongArray("since", when);
        entityData.set(SHAPE, shape);
    }

    /** They turn back, and are gone. */
    void leave() {
        if (leaving()) return;
        CompoundTag shape = entityData.get(SHAPE).copy();
        shape.putLong("left", level().getGameTime());
        entityData.set(SHAPE, shape);
    }

    public boolean leaving() {
        return leftAt != 0;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SHAPE, new CompoundTag()).define(GONE, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == SHAPE) {
            CompoundTag shape = entityData.get(SHAPE);
            if (!shape.contains("seed")) return;
            if (tide == null) {
                tide = new Tide(shape.getInt("seed"), shape.getFloat("side"), shape.getFloat("arc"), shape.getFloat("pace"));
                byte[] samples = shape.getByteArray("looks");
                for (int i = 0; i < samples.length; i++) if (samples[i] != 0) looks[i] = ResourceLocation.parse(shape.getString("look" + samples[i]));
            }
            running = shape.getBoolean("run");
            until = shape.getIntArray("until");
            since = shape.getLongArray("since");
            leftAt = shape.getLong("left");
        }
        if (key == GONE && level().isClientSide()) {
            CompoundTag tag = entityData.get(GONE);
            BitSet down = BitSet.valueOf(tag.getLongArray("fell"));
            if (onFall != null) {
                BitSet now = (BitSet) down.clone();
                now.andNot(fell);
                now.stream().forEach(onFall);
            }
            fell = down;
            gone = BitSet.valueOf(tag.getLongArray("gone"));
            lost = gone.cardinality();
        }
    }

    public int count() {
        return until.length == 0 ? 0 : until[until.length - 1];
    }

    public int left() {
        return count() - lost;
    }

    public int lost() {
        return lost;
    }

    /** Seconds since the first of them set out. */
    public float age() {
        return since.length == 0 ? 0 : (level().getGameTime() - since[0]) / 20F;
    }

    public boolean running() {
        return running;
    }

    public boolean has(int i) {
        return !gone.get(i);
    }

    public @Nullable ResourceLocation look(int i) {
        return tide == null ? null : looks[tide.look(i) & (looks.length - 1)];
    }

    /** Where the {@code i}th is, from the middle; {@code moved} is how many they have moved up by. */
    public void where(int i, float partial, float moved, Tide.One out) {
        int lot = 0;
        while (lot < until.length - 1 && i >= until[lot]) lot++;
        long now = level().getGameTime();
        tide.place(i, Math.max(0, now - since[lot] + partial) / 20F, (now % 24000 + partial) / 20F, moved, leftAt == 0 ? 0 : Math.max(0, now - leftAt + partial) / 20F, out);
    }

    public boolean ready() {
        return tide != null && count() > 0;
    }

    /** It is no longer one of them: it turned real, or fell. */
    void take(int i, boolean felled) {
        if (gone.get(i)) return;
        gone.set(i);
        if (felled) fell.set(i);
        lost++;
        changed = true;
    }

    /** So many of those nearest to {@code at} are no longer of them. */
    void takeNearest(Vec3 at, int number) {
        Tide.One one = new Tide.One();
        while (number-- > 0 && left() > 0) {
            int nearest = -1;
            double best = Double.POSITIVE_INFINITY;
            for (int i = gone.nextClearBit(0); i < count(); i = gone.nextClearBit(i + 1)) {
                stands(i, one);
                double dx = getX() + one.x - at.x, dz = getZ() + one.z - at.z, d = dx * dx + dz * dz;
                if (d >= best) continue;
                best = d;
                nearest = i;
            }
            take(nearest, false);
        }
    }

    /** Where the {@code i}th is for the server, its height aside: as {@link #where}, but that they make way for players; whether it can have come there. */
    boolean stands(int i, Tide.One one) {
        where(i, 0, lost, one);
        for (Player p : level().players()) if (!p.isSpectator()) one.makeWay(p.getX() - getX(), p.getZ() - getZ());
        return footing == null || footing.has(getX() + one.x, getZ() + one.z);
    }

    /** The ground there, as the server has it. */
    Vec3 on(Tide.One one) {
        double x = getX() + one.x, z = getZ() + one.z;
        return new Vec3(x, height(Mth.floor(x), Mth.floor(z)), z);
    }

    private int height(int x, int z) {
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** Whether it is one of two kinds: an eighth of them are runners, the rest the common ones. */
    public boolean runner(int i) {
        return tide != null && (tide.look(i) >> 6 & 7) == 0;
    }

    /** Those within {@code radius} of {@code centre}, by their numbers. */
    IntList about(Vec3 centre, double radius) {
        IntList found = new IntArrayList();
        if (!ready() || leaving()) return found;
        Tide.One one = new Tide.One();
        for (int i = gone.nextClearBit(0); i < count(); i = gone.nextClearBit(i + 1)) {
            if (!stands(i, one)) continue;
            double dx = getX() + one.x - centre.x, dz = getZ() + one.z - centre.z;
            if (dx * dx + dz * dz <= radius * radius && Math.abs(on(one).y - centre.y) <= radius + 3) found.add(i);
        }
        return found;
    }

    /** The middle goes after {@code to}, no faster than they can run. */
    void after(Vec3 to, double blocks) {
        Vec3 way = to.subtract(position());
        double far = way.horizontalDistance();
        setPos(far <= blocks ? to : position().add(way.x / far * blocks, Mth.clamp(way.y, -1, 1), way.z / far * blocks));
        long now = level().getGameTime();
        if (now - looked < 40 && now >= looked) return;
        looked = now;
        footing = new Footing(Mth.floor(getX()), Mth.floor(getZ()), (x, z) -> level().hasChunk(x >> 4, z >> 4) ? height(x, z) : Float.NaN);
    }

    @Override
    public void tick() {
        if (level().isClientSide()) {
            xo = getX();
            yo = getY();
            zo = getZ();
            if (heading != null) setPos(position().lerp(heading, 0.15));
            return;
        }
        if (changed) {
            changed = false;
            CompoundTag tag = new CompoundTag();
            tag.putLongArray("gone", gone.toLongArray());
            tag.putLongArray("fell", fell.toLongArray());
            entityData.set(GONE, tag);
        }
        if (leaving() && level().getGameTime() - leftAt > LEAVES) discard();
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        heading = new Vec3(x, y, z);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSqr) {
        return true;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
