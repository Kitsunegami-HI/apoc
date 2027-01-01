package dev.apoc.mobs.horde;

import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Strain;
import dev.apoc.mobs.threat.Peril;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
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
 * Those in front turn real as the {@link Horde} has room for more. Besides there are those on their way ({@link Leaver}),
 * which were some of it, or real: nobody is ever simply not there any more, but where nobody can see it.
 */
public final class HordeSea extends Entity {
    /** So many of them there are at most, and from how many a horde is one. */
    public static final int MOST = 6000, LEAST = 200;
    /** What befell them is told to clients in lots, at most one each so many ticks; the last few are kept, for those who miss one. */
    private static final int TELLS = 2, KEPT = 6;
    /** With nobody left and nobody on the way it stays so long, in ticks: on a client the last of them may still be walking. */
    private static final int IDLE = 80;
    private static final EntityDataAccessor<CompoundTag> SHAPE = SynchedEntityData.defineId(HordeSea.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> GONE = SynchedEntityData.defineId(HordeSea.class, EntityDataSerializers.COMPOUND_TAG);

    private @Nullable Tide tide;
    /** Those of each look, by chance. */
    private final ResourceLocation[] looks = new ResourceLocation[64];
    /**
     * How many there were in all once each lot of them had set out, when that was, and how many before them had left by then:
     * they take the places of those.
     */
    private int[] until = {}, holes = {};
    private long[] since = {};
    private BitSet gone = new BitSet();
    private int missing;
    /** How many of those gone fell or turned real: by so many the others have moved up. Who leaves leaves a gap. */
    private int lost;
    private boolean changed;

    // --- the server's
    /** Where they can have come to, and when that was looked at. */
    private @Nullable Footing footing;
    private long looked = Long.MIN_VALUE, told, busy;
    /** All before this one were gone when that was last told. */
    private int known;
    private final Int2ObjectLinkedOpenHashMap<Leaver> leavers = new Int2ObjectLinkedOpenHashMap<>();
    private int strangers;
    /** What is still to be told, and what was. */
    private final IntList falls = new IntArrayList(), turns = new IntArrayList(), backs = new IntArrayList();
    private ListTag walks = new ListTag();
    private final Deque<CompoundTag> news = new ArrayDeque<>();
    private int tellings;

    // --- the client's
    /** Whom it tells what befalls them. */
    public interface Watcher {
        void falls(int id);

        void turns(int id);

        /** One that was real goes: {@code entity} is that one, if it is still there. */
        void walks(int id, ResourceLocation kind, @Nullable ResourceLocation strain, Vec3 at, float yaw, @Nullable Entity entity);

        /** It is real again. */
        void stays(int id);
    }

    /** What is told is news for so long, in ticks: whoever comes later does not see those go who went before. */
    private static final int NEWS = 12;
    private @Nullable Watcher watcher;
    private int heard;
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
        sea.busy = level.getGameTime();
        if (count > 0) sea.swell(count, since);
        return level.addFreshEntity(sea) ? sea : null;
    }

    /** So many more come, from the horizon, to where there is room among and behind those there are; how many did. */
    int swell(int count) {
        return swell(count, 0);
    }

    private int swell(int count, int ago) {
        int more = Math.min(count, MOST - left());
        if (more <= 0) return 0;
        CompoundTag shape = entityData.get(SHAPE).copy();
        // Lots of which nobody is left, as all know by now, need not be known any more.
        int from = 0, first = level().getGameTime() > told ? known : 0;
        while (from < until.length && until[from] <= first) from++;
        int n = until.length - from + 1;
        int[] all = new int[n], holed = new int[n];
        long[] when = new long[n];
        System.arraycopy(until, from, all, 0, n - 1);
        System.arraycopy(holes, from, holed, 0, n - 1);
        System.arraycopy(since, from, when, 0, n - 1);
        all[n - 1] = count() + more;
        holed[n - 1] = count() - lost - left();
        when[n - 1] = level().getGameTime() - ago;
        shape.putIntArray("until", all);
        shape.putIntArray("holes", holed);
        shape.putLongArray("since", when);
        entityData.set(SHAPE, shape);
        return more;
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
            until = shape.getIntArray("until");
            holes = shape.getIntArray("holes");
            since = shape.getLongArray("since");
        }
        if (key == GONE && level().isClientSide()) hear(entityData.get(GONE));
    }

    /** Client side: {@code watcher} is told from now on, and of what has just been. */
    public void watch(Watcher watcher) {
        if (this.watcher != null) return;
        this.watcher = watcher;
        news(entityData.get(GONE));
    }

    private void news(CompoundTag tag) {
        if (watcher == null) return;
        ListTag lots = tag.getList("news", Tag.TAG_COMPOUND);
        for (int k = 0; k < lots.size(); k++) {
            CompoundTag lot = lots.getCompound(k);
            int n = lot.getInt("n");
            if (n <= heard) continue;
            heard = n;
            if (level().getGameTime() - lot.getLong("at") > NEWS) continue;
            for (int i : lot.getIntArray("turn")) watcher.turns(i);
            ListTag walk = lot.getList("walk", Tag.TAG_COMPOUND);
            for (int w = 0; w < walk.size(); w++) {
                CompoundTag one = walk.getCompound(w);
                watcher.walks(one.getInt("id"), ResourceLocation.parse(one.getString("kind")), one.contains("strain") ? ResourceLocation.parse(one.getString("strain")) : null,
                        new Vec3(one.getDouble("x"), one.getDouble("y"), one.getDouble("z")), one.getFloat("yaw"), level().getEntity(one.getInt("was")));
            }
            for (int i : lot.getIntArray("fall")) watcher.falls(i);
            for (int i : lot.getIntArray("back")) watcher.stays(i);
        }
    }

    private void hear(CompoundTag tag) {
        // What befell some of them comes first: they are still where they were as it does.
        news(tag);
        int from = tag.getInt("from");
        BitSet rest = BitSet.valueOf(tag.getLongArray("gone"));
        gone = new BitSet();
        gone.set(0, from);
        rest.stream().forEach(i -> gone.set(from + i));
        missing = gone.cardinality();
        lost = tag.getInt("lost");
    }

    private void tell() {
        changed = false;
        told = level().getGameTime();
        CompoundTag lot = new CompoundTag();
        lot.putInt("n", ++tellings);
        lot.putLong("at", told);
        if (!falls.isEmpty()) lot.putIntArray("fall", falls.toIntArray());
        if (!turns.isEmpty()) lot.putIntArray("turn", turns.toIntArray());
        if (!backs.isEmpty()) lot.putIntArray("back", backs.toIntArray());
        if (!walks.isEmpty()) lot.put("walk", walks);
        falls.clear();
        turns.clear();
        backs.clear();
        walks = new ListTag();
        news.add(lot);
        if (news.size() > KEPT) news.removeFirst();
        CompoundTag tag = new CompoundTag();
        ListTag lots = new ListTag();
        lots.addAll(news);
        tag.put("news", lots);
        // All before the first that is left are gone: that much is soon said.
        int from = known = Math.min(gone.nextClearBit(0), count());
        tag.putInt("from", from);
        tag.putLongArray("gone", gone.get(from, Math.max(from, count())).toLongArray());
        tag.putInt("lost", lost);
        entityData.set(GONE, tag);
    }

    /** How many there have ever been: each has its number below this. */
    public int count() {
        return until.length == 0 ? 0 : until[until.length - 1];
    }

    /** In how many lots they came, of those that are left. */
    int lots() {
        return until.length;
    }

    /** How many there are, but for those on their way. */
    public int left() {
        return count() - missing;
    }

    public int lost() {
        return lost;
    }

    public boolean has(int i) {
        return !gone.get(i);
    }

    public int first() {
        return gone.nextClearBit(0);
    }

    /** The next that is there, after the {@code i}th; {@link #count()} for none. */
    public int next(int i) {
        return Math.min(gone.nextClearBit(i + 1), count());
    }

    public @Nullable ResourceLocation look(int i) {
        return tide == null ? null : looks[tide.look(i) & (looks.length - 1)];
    }

    /** Whether it is one of two kinds: an eighth of them are runners, the rest the common ones. */
    public boolean runner(int i) {
        return tide != null && (tide.look(i) >> 6 & 7) == 0;
    }

    /** What the {@code i}th looks like, as an entity type's. */
    public ResourceLocation kind(int i) {
        return (runner(i) ? InfectedTypes.RUNNER : InfectedTypes.SHAMBLER).getId();
    }

    /** Where the {@code i}th is, from the middle; {@code moved} is how many they have moved up by. */
    public void where(int i, float partial, float moved, Tide.One out) {
        int low = 0, high = until.length - 1;
        while (low < high) {
            int middle = low + high >>> 1;
            if (i < until[middle]) high = middle;
            else low = middle + 1;
        }
        long now = level().getGameTime();
        tide.place(i, Math.max(0, now - since[low] + partial) / 20F, (now % 24000 + partial) / 20F, i - moved - holes[low], out);
    }

    /** Whether it can be drawn at all. */
    public boolean ready() {
        return tide != null;
    }

    /** Seconds since the first of them that are left set out. */
    public float age() {
        return since.length == 0 ? 0 : (level().getGameTime() - since[0]) / 20F;
    }

    private void off(int i) {
        gone.set(i);
        missing++;
        changed = true;
    }

    /** It is no longer one of them: it turned real, or fell. */
    void take(int i, boolean felled) {
        if (gone.get(i)) return;
        off(i);
        lost++;
        if (felled) falls.add(i);
    }

    // --- those on their way

    public Collection<Leaver> leavers() {
        return leavers.values();
    }

    public @Nullable Leaver leaver(int id) {
        return leavers.get(id);
    }

    /** The {@code i}th turns and goes. */
    public void send(int i) {
        if (gone.get(i)) return;
        Tide.One one = new Tide.One();
        boolean there = stands(i, one);
        off(i);
        // In a wall or a yard it was not to be seen.
        if (!there) return;
        leavers.put(i, new Leaver(i, kind(i), runner(i) ? null : look(i), getX() + one.x, (float) on(one).y, getZ() + one.z, one.yaw, one.step, getX(), getZ()));
        turns.add(i);
    }

    /** One that was real goes as one of them: it is for the caller to take it out of the world, a moment later. */
    void send(Mob mob) {
        ResourceLocation kind = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        send(kind, mob instanceof Infected infected ? infected.strainId() : null, mob.position(), mob.yBodyRot, mob.getId());
    }

    /** So does one of a {@link HordeCrowd}, which has no number here. */
    void send(ResourceLocation kind, @Nullable ResourceLocation strain, Vec3 at, float yaw, int was) {
        int id = -1 - strangers++;
        leavers.put(id, new Leaver(id, kind, strain, at.x, (float) at.y, at.z, yaw, 0, getX(), getZ()));
        CompoundTag one = new CompoundTag();
        one.putInt("id", id);
        one.putString("kind", kind.toString());
        if (strain != null) one.putString("strain", strain.toString());
        one.putDouble("x", at.x);
        one.putDouble("y", at.y);
        one.putDouble("z", at.z);
        one.putFloat("yaw", yaw);
        one.putInt("was", was);
        walks.add(one);
        changed = true;
    }

    /** One on its way is no longer: it fell, or is real again. */
    void stop(int id, boolean felled) {
        if (leavers.remove(id) == null) return;
        (felled ? falls : backs).add(id);
        changed = true;
    }

    /** So many of those nearest to {@code at} are no longer of them. */
    void takeNearest(Vec3 at, int number) {
        Tide.One one = new Tide.One();
        while (number-- > 0 && left() > 0) {
            int nearest = -1;
            double best = Double.POSITIVE_INFINITY;
            for (int i = first(); i < count(); i = next(i)) {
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

    /** Whether who stands there can have come there on foot, and so goes off as one of them. */
    boolean reaches(Vec3 at) {
        return footing == null || footing.has(at.x, at.z);
    }

    /** The ground there, as the server has it. */
    Vec3 on(Tide.One one) {
        return on(getX() + one.x, getZ() + one.z);
    }

    Vec3 on(double x, double z) {
        return new Vec3(x, height(Mth.floor(x), Mth.floor(z)), z);
    }

    private float ground(int x, int z) {
        return level().hasChunk(x >> 4, z >> 4) ? height(x, z) : Float.NaN;
    }

    private int height(int x, int z) {
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** Those within {@code radius} of {@code centre}, by their numbers, those on their way too. */
    IntList about(Vec3 centre, double radius) {
        IntList found = new IntArrayList();
        if (!ready()) return found;
        Tide.One one = new Tide.One();
        for (int i = first(); i < count(); i = next(i)) if (stands(i, one) && within(on(one), centre, radius)) found.add(i);
        for (Leaver l : leavers.values()) if (within(on(l.x, l.z), centre, radius)) found.add(l.id);
        return found;
    }

    private static boolean within(Vec3 at, Vec3 centre, double radius) {
        double dx = at.x - centre.x, dz = at.z - centre.z;
        return dx * dx + dz * dz <= radius * radius && Math.abs(at.y - centre.y) <= radius + 3;
    }

    /** The middle goes after {@code to}, no faster than they can run. */
    void after(Vec3 to, double blocks) {
        Vec3 way = to.subtract(position());
        double far = way.horizontalDistance();
        setPos(far <= blocks ? to : position().add(way.x / far * blocks, Mth.clamp(way.y, -1, 1), way.z / far * blocks));
    }

    /** Somebody means to have more of them yet. */
    void stay() {
        busy = level().getGameTime();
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
        long now = level().getGameTime();
        if (left() > 0 || !leavers.isEmpty()) {
            busy = now;
            if (now - looked >= 40 || now < looked) {
                looked = now;
                footing = new Footing(Mth.floor(getX()), Mth.floor(getZ()), this::ground);
            }
        }
        if (now % 4 == 0) leavers.values().removeIf(l -> {
            l.go(footing, (x, z) -> ground(Mth.floor(x), Mth.floor(z)), 0.2F);
            return l.gone();
        });
        if (changed && now - told >= TELLS) tell();
        if (now - busy > IDLE) discard();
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
