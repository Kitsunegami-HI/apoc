package dev.apoc.raid.nest;

import dev.apoc.raid.ApocRaid;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

/** One nest: its core, its veins and the doors they jam ({@link Nests}, which keeps them with the world). */
public final class Nest {
    /** Where a nest stands. */
    public enum State {
        /** Its core lives; its veins may still be growing. */
        ALIVE,
        /** Its core is dead: its veins fall away outward from there. */
        FADING,
        /** Its time is over (the map made new, its structure taken away): what is left goes unseen, as its chunks are loaded. */
        GONE
    }

    /** For {@link #epoch}: it is in a structure that changes place, and goes with that. */
    static final long MOVES = -1;

    /** Its core, the entity. */
    final UUID core;
    /** The cell its core stands in. */
    final BlockPos at;
    final ResourceLocation kind;
    /** Where its time is told ({@link dev.apoc.raid.director.Occupations#home}): it does not outlive that region's epoch it came in, or goes with its structure ({@link #MOVES}). */
    final BlockPos home;
    final long epoch;
    State state = State.ALIVE;
    /** Its veins, by chunk ({@link ChunkPos#asLong}). */
    final Long2ObjectOpenHashMap<LongOpenHashSet> veins = new Long2ObjectOpenHashMap<>();
    /** The doors it jams, each by the block it goes by. */
    final LongOpenHashSet doors = new LongOpenHashSet();
    /** Whether a living sample has been drawn from its core. */
    boolean sampled;
    /** The game time its last wave came. */
    long called = Long.MIN_VALUE / 2;

    /** It grows: first the search where to, then what it is still to put down (as nobody sees). */
    boolean seeking;
    final Deque<Growth.Vein> growing = new ArrayDeque<>();
    final Deque<Growth.Door> reaching = new ArrayDeque<>();

    // Not kept.

    /** The search; begun afresh if the world is loaded in the middle of it, nothing being put down before its end. */
    @Nullable Growth growth;
    /** How roused it is, 0–100; the game time something last roused it. */
    float alert;
    long roused = Long.MIN_VALUE / 2;
    /** The game time a loud noise near last did. */
    long heard = Long.MIN_VALUE / 2;
    /** Torn this tick: where, and by whom. */
    @Nullable BlockPos torn;
    @Nullable UUID tornBy;
    /** Fading: for how long, and its veins and doors by how far off they are. */
    int faded;
    @Nullable LongArrayList order;
    /** The glands about it that are still alight then; null until they have been looked for. */
    @Nullable LongArrayList alight;

    Nest(UUID core, BlockPos at, ResourceLocation kind, BlockPos home, long epoch) {
        this.core = core;
        this.at = at.immutable();
        this.kind = kind;
        this.home = home.immutable();
        this.epoch = epoch;
    }

    public UUID core() {
        return core;
    }

    public BlockPos at() {
        return at;
    }

    public BlockPos home() {
        return home;
    }

    public ResourceLocation kindId() {
        return kind;
    }

    public NestKind kind() {
        return NestKind.LOADER.get(kind).orElse(NestKind.DEFAULT);
    }

    public State state() {
        return state;
    }

    /** How roused it is, 0–100. */
    public float alert() {
        return alert;
    }

    public boolean sampled() {
        return sampled;
    }

    public LongSet doors() {
        return doors;
    }

    /** Whether all of it is there that is to be. */
    public boolean grown() {
        return !seeking && growing.isEmpty() && reaching.isEmpty();
    }

    public boolean has(BlockPos vein) {
        LongOpenHashSet in = veins.get(ChunkPos.asLong(vein));
        return in != null && in.contains(vein.asLong());
    }

    public int size() {
        int size = 0;
        for (LongOpenHashSet in : veins.values()) size += in.size();
        return size;
    }

    /** Every vein of it. */
    public LongArrayList all() {
        LongArrayList all = new LongArrayList(size());
        for (LongOpenHashSet in : veins.values()) all.addAll(in);
        return all;
    }

    void add(long vein) {
        veins.computeIfAbsent(chunk(vein), c -> new LongOpenHashSet()).add(vein);
    }

    boolean drop(long vein) {
        long chunk = chunk(vein);
        LongOpenHashSet in = veins.get(chunk);
        if (in == null || !in.remove(vein)) return false;
        if (in.isEmpty()) veins.remove(chunk);
        return true;
    }

    static long chunk(long pos) {
        return ChunkPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("core", core);
        tag.putLong("at", at.asLong());
        tag.putString("kind", kind.toString());
        tag.putLong("home", home.asLong());
        tag.putLong("epoch", epoch);
        tag.putString("state", state.name());
        tag.putLongArray("veins", all().toLongArray());
        tag.putLongArray("doors", doors.toLongArray());
        tag.putBoolean("sampled", sampled);
        tag.putLong("called", called);
        if (seeking) tag.putBoolean("seeking", true);
        if (!growing.isEmpty()) {
            tag.putLongArray("growing", growing.stream().mapToLong(Growth.Vein::pos).toArray());
            tag.putIntArray("faces", growing.stream().mapToInt(Growth.Vein::faces).toArray());
        }
        if (!reaching.isEmpty()) tag.putLongArray("reaching", reaching.stream().mapToLong(Growth.Door::pos).toArray());
        return tag;
    }

    static @Nullable Nest load(CompoundTag tag) {
        if (!tag.hasUUID("core") || !tag.contains("at", Tag.TAG_LONG)) return null;
        ResourceLocation kind = ResourceLocation.tryParse(tag.getString("kind"));
        Nest nest = new Nest(tag.getUUID("core"), BlockPos.of(tag.getLong("at")), kind == null ? ApocRaid.id("building") : kind,
                BlockPos.of(tag.getLong("home")), tag.getLong("epoch"));
        for (State s : State.values()) if (s.name().equals(tag.getString("state"))) nest.state = s;
        for (long vein : tag.getLongArray("veins")) nest.add(vein);
        for (long door : tag.getLongArray("doors")) nest.doors.add(door);
        nest.sampled = tag.getBoolean("sampled");
        nest.called = tag.getLong("called");
        nest.seeking = tag.getBoolean("seeking");
        long[] growing = tag.getLongArray("growing");
        int[] faces = tag.getIntArray("faces");
        for (int i = 0; i < Math.min(growing.length, faces.length); i++) nest.growing.add(new Growth.Vein(growing[i], faces[i]));
        for (long door : tag.getLongArray("reaching")) nest.reaching.add(new Growth.Door(door, 0));
        return nest;
    }
}
