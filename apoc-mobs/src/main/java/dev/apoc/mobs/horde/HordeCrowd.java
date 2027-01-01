package dev.apoc.mobs.horde;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Strain;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One tracking point. Joining observers get the whole state, the others only a new road, clock or set of departures. */
public final class HordeCrowd extends Entity {
    private static final EntityDataAccessor<CompoundTag> ROAD = SynchedEntityData.defineId(HordeCrowd.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> PEOPLE = SynchedEntityData.defineId(HordeCrowd.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> CLOCK = SynchedEntityData.defineId(HordeCrowd.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> GONE = SynchedEntityData.defineId(HordeCrowd.class, EntityDataSerializers.COMPOUND_TAG);

    private Walkers way;
    private final ResourceLocation[] looks = new ResourceLocation[64];
    private final Walkers.Walker one = new Walkers.Walker();
    private BitSet gone = new BitSet();
    private int count;
    private long since;
    private double free, packed;
    private boolean stopped, sentDirectly;
    private final Set<ServerPlayer> watching = new HashSet<>();
    private AABB bounds;

    public HordeCrowd(EntityType<? extends HordeCrowd> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true;
    }

    public static @Nullable HordeCrowd place(ServerLevel level, List<Walkers.Point> path, int count, int seed, double head) {
        HordeCrowd crowd = InfectedTypes.HORDE_CROWD.get().create(level);
        if (crowd == null) return null;
        crowd.road(new Walkers(path, seed, count, 0));
        crowd.clock(head, head, false);
        // A small sample of the local shambler mix. The client's data packs need not know the biome rules.
        Walkers.Point start = path.getFirst();
        BlockPos pos = BlockPos.containing(start.x(), start.y(), start.z());
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var biome = chunk.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()));
        RandomSource random = RandomSource.create(seed);
        CompoundTag people = new CompoundTag();
        people.putInt("n", count);
        List<ResourceLocation> palette = new ArrayList<>();
        byte[] samples = new byte[crowd.looks.length];
        for (int i = 0; i < samples.length; i++) {
            ResourceLocation look = Strain.draw(InfectedTypes.SHAMBLER.get(), biome, random);
            if (look == null) continue;
            if (!palette.contains(look)) {
                palette.add(look);
                people.putString(Integer.toString(palette.size()), look.toString());
            }
            samples[i] = (byte) (palette.indexOf(look) + 1);
        }
        if (!palette.isEmpty()) people.putByteArray("looks", samples);
        crowd.entityData.set(PEOPLE, people);
        crowd.center();
        return level.addFreshEntity(crowd) ? crowd : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ROAD, new CompoundTag()).define(PEOPLE, new CompoundTag()).define(CLOCK, new CompoundTag()).define(GONE, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == ROAD) way = Walkers.decode(entityData.get(ROAD).getIntArray("p"));
        if (key == PEOPLE) {
            CompoundTag people = entityData.get(PEOPLE);
            count = people.getInt("n");
            byte[] samples = people.getByteArray("looks");
            for (int i = 0; i < samples.length; i++) {
                if (samples[i] != 0) looks[i] = ResourceLocation.parse(people.getString(Byte.toString(samples[i])));
            }
        }
        if (key == CLOCK) {
            CompoundTag clock = entityData.get(CLOCK);
            free = clock.getDouble("f");
            packed = clock.getDouble("p");
            since = clock.getLong("t");
            stopped = clock.getBoolean("s");
        }
        if (key == GONE) gone = BitSet.valueOf(entityData.get(GONE).getLongArray("g"));
    }

    /** Vanilla may skip the stationary marker outside simulation distance even while players track it. */
    void sendChanges() {
        if (!entityData.isDirty()) return;
        var changes = entityData.packDirty();
        if (changes == null) return;
        sentDirectly = true;
        var packet = new ClientboundSetEntityDataPacket(getId(), changes);
        for (ServerPlayer player : watching) player.connection.send(packet);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        watching.add(player);
        // The pairing packet carries ServerEntity's cached values, which may predate a direct send.
        if (sentDirectly) player.connection.send(new ClientboundSetEntityDataPacket(getId(), entityData.getNonDefaultValues()));
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        watching.remove(player);
        super.stopSeenByPlayer(player);
    }

    private void road(Walkers line) {
        CompoundTag data = new CompoundTag();
        data.putIntArray("p", line.encode());
        entityData.set(ROAD, data);
    }

    private void clock(double travel, double limit, boolean hold) {
        CompoundTag data = new CompoundTag();
        data.putDouble("f", travel);
        data.putDouble("p", limit);
        data.putLong("t", level().getGameTime());
        data.putBoolean("s", hold);
        entityData.set(CLOCK, data);
    }

    public Walkers way() {
        return way;
    }

    public Walkers.Point end() {
        return way.end();
    }

    public int count() {
        return count;
    }

    public int left() {
        return count - gone.cardinality();
    }

    public int first() {
        return gone.nextClearBit(0);
    }

    public int last() {
        return gone.previousClearBit(count - 1);
    }

    public @Nullable ResourceLocation look(int bits) {
        return looks[bits & (looks.length - 1)];
    }

    /** A bend can put the centre of the bounds off the road. Aim for an actual walker. */
    public @Nullable Vec3 pickup(Predicate<Walkers.Walker> clear) {
        int i = nearest(position(), clear);
        if (i < 0 || !walker(i, 0, one)) return null;
        return new Vec3(one.x, one.y, one.z);
    }

    private int nearest(Vec3 at, Predicate<Walkers.Walker> eligible) {
        int nearest = -1;
        double best = Double.POSITIVE_INFINITY;
        for (int i = first(); i < count; i++) {
            if (!walker(i, 0, one)) continue;
            double d = at.distanceToSqr(one.x, one.y, one.z);
            if (d < best && eligible.test(one)) {
                best = d;
                nearest = i;
            }
        }
        return nearest;
    }

    /** All of them go on as others: it is gone in so many ticks. */
    void noMore(int ticks) {
        ends = level().getGameTime() + ticks;
    }

    private long ends = Long.MAX_VALUE;

    /** Only if the road is empty do we draw on those still waiting to enter it. */
    void takeNearest(Vec3 at, int number) {
        while (number-- > 0 && first() < count) {
            int i = nearest(at, w -> true);
            gone.set(i < 0 ? first() : i);
        }
        syncGone();
    }

    void removeWalker(int index) {
        gone.set(index);
        syncGone();
    }

    private void syncGone() {
        CompoundTag data = new CompoundTag();
        data.putLongArray("g", gone.toLongArray());
        entityData.set(GONE, data);
    }

    public boolean walker(int index, float partial, Walkers.Walker out) {
        if (index >= count || gone.get(index) || way == null) return false;
        double advance = (level().getGameTime() - since + partial) * Walkers.PACE;
        return way.place(index, free + advance, stopped ? packed : packed + advance, stopped, out);
    }

    /** Only the front stops at once. Those still coming close the gaps until the packed line catches them. */
    void hold(boolean hold) {
        // After a shot the next walker can still be waiting off the road. Restart the clock for it too.
        if (hold == stopped || hold && !walker(first(), 0, one)) return;
        double advance = (level().getGameTime() - since) * Walkers.PACE;
        clock(free + advance, hold ? way.stop(first(), one.along, packed + advance) : packed, hold);
    }

    boolean near(Vec3 player, double radius) {
        boolean onRoad = false;
        for (int i = first(); i < count; i++) {
            if (!walker(i, 0, one)) continue;
            onRoad = true;
            if (player.distanceToSqr(one.x, one.y, one.z) <= radius * radius) return true;
        }
        // Between arrivals, those waiting at the start still belong to this horde.
        Walkers.Point start = way.point(0);
        return !onRoad && player.distanceToSqr(start.x(), start.y(), start.z()) <= radius * radius;
    }

    AABB bounds() {
        return bounds;
    }

    void center() {
        double x = Double.POSITIVE_INFINITY, y = x, z = x, ex = -x, ey = -x, ez = -x;
        for (int i = first(); i < count; i++) {
            if (!walker(i, 0, one)) continue;
            x = Math.min(x, one.x);
            y = Math.min(y, one.y);
            z = Math.min(z, one.z);
            ex = Math.max(ex, one.x);
            ey = Math.max(ey, one.y);
            ez = Math.max(ez, one.z);
        }
        if (!Double.isFinite(x)) return;
        bounds = new AABB(x, y, z, ex, ey + 2, ez);
        Vec3 middle = bounds.getCenter();
        // NeoForge asks for the destination chunk on every move, even for a marker.
        ServerLevel level = (ServerLevel) level();
        if (level.getChunkSource().getChunkNow((int) Math.floor(middle.x) >> 4, (int) Math.floor(middle.z) >> 4) != null) {
            setPos(middle.x, middle.y - 1, middle.z);
        }
    }

    void redirect(List<Walkers.Point> ahead) {
        if (!walker(first(), 0, one)) return;
        double head = one.along;
        int last = last();
        double tail = walker(last, 0, one) ? one.along : way.start();
        if (ahead.isEmpty() && tail - way.start() <= 16) return;
        Walkers joined = way.join(Math.max(way.start(), tail - 2), head, ahead, first());
        if (joined != way) road(joined);
    }

    @Override
    public void tick() {
        if (!level().isClientSide() && level().getGameTime() >= ends) discard();
        if (!level().isClientSide() || count == 0 || random.nextInt(100) != 0) return;
        Player listener = level().players().stream().filter(Player::isLocalPlayer).findFirst().orElse(null);
        if (listener == null) return;
        double best = 48 * 48;
        Vec3 where = null;
        for (int i = first(); i < count; i++) {
            if (!walker(i, 0, one)) continue;
            double d = listener.distanceToSqr(one.x, one.y, one.z);
            if (d >= best) continue;
            best = d;
            where = new Vec3(one.x, one.y, one.z);
        }
        if (where != null) level().playLocalSound(where.x, where.y, where.z, MobsSounds.INFECTED_AMBIENT.get(), SoundSource.HOSTILE, 0.35F, 0.9F, true);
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
