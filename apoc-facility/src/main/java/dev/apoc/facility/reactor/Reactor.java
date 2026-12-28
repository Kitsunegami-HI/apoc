package dev.apoc.facility.reactor;

import com.mojang.serialization.Codec;
import dev.apoc.facility.radiation.Flare;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * What there is to know on the server of one reactor in one stretch between two refreshes of the map ({@code epoch}); in the next it
 * is as new, whatever its blocks say. Kept by {@link Reactors} with the level, not with the source: that is put back only if it has changed.
 */
final class Reactor {
    /** How far the dose reaches after the blast, in blocks, all of it steady; and round a lump of fuel, and how strong at that. */
    static final double REACH = 120, LUMP_REACH = 4, LUMP = 6;
    /** What is left of a source's strength at the edge of its reach. */
    private static final double AT_THE_EDGE = 0.1;

    final BlockPos source;
    final Sight sight;
    /** Where the time of the building is told, and which epoch that is there. */
    final BlockPos home;
    long epoch;
    /** The stretches that have had their draw, a bit each. */
    int drawn;
    /** How often somebody has pushed the bundle. */
    int pushes;
    Course course = Course.QUIET;
    /** Where the lumps lie that the blast threw out. */
    List<BlockPos> lumps = List.of();
    /** The chunks in which what is left has still to take the place of what was there; and whether the lid is still to come down. */
    final Set<Long> left = new HashSet<>();
    boolean lid;
    /** Whether what is left stands there: also in the next epoch, until the building has been put back. */
    boolean torn;

    // ---- Not kept.
    /** The players that have been told of it as it is now. */
    final Set<UUID> told = new HashSet<>();
    Course lastTold = Course.QUIET;
    /** Its smoke. */
    int smoke;

    Reactor(BlockPos source, Sight sight, BlockPos home, long epoch) {
        this.source = source.immutable();
        this.sight = sight;
        this.home = home.immutable();
        this.epoch = epoch;
    }

    Vec3 pit() {
        return sight.pit();
    }

    /** Nothing to remember of it: it is as built, and nobody has touched it. */
    boolean blank() {
        return course.equals(Course.QUIET) && drawn == 0 && pushes == 0 && !torn && left.isEmpty() && !lid;
    }

    /** The map has been made new: it is another epoch. */
    void renew(long epoch) {
        this.epoch = epoch;
        drawn = 0;
        pushes = 0;
        course = Course.QUIET;
        lumps = List.of();
        left.clear();
        lid = false;
        told.clear();
        lastTold = Course.QUIET;
    }

    /** What clients are told at {@code time}: not of what is only to come. */
    Course shown(long time) {
        return course.omen() != Course.NEVER && !course.gone() && time < course.omen() ? new Course(course.flares(), course.stays(), Course.NEVER, Course.NEVER, Course.NEVER) : course;
    }

    double share(long time, Flare flare) {
        return course.share(time, flare);
    }

    /** The dose a second at {@code pos} after the blast, from a source that is {@code strong} at its middle: walls do not stop it, and near a lump there is more. */
    double dose(Vec3 pos, double strong) {
        double dose = strong * reaching(pos.distanceTo(Vec3.atCenterOf(source)), REACH);
        for (BlockPos lump : lumps) dose += LUMP * reaching(pos.distanceTo(Vec3.atCenterOf(lump)), LUMP_REACH);
        return dose;
    }

    private static double reaching(double far, double reach) {
        return far > reach ? 0 : 1 - (1 - AT_THE_EDGE) * far / reach;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("source", source.asLong());
        tag.put("sight", Sight.CODEC.encodeStart(NbtOps.INSTANCE, sight).getOrThrow());
        tag.putLong("home", home.asLong());
        tag.putLong("epoch", epoch);
        tag.putInt("drawn", drawn);
        tag.putInt("pushes", pushes);
        tag.put("course", Course.CODEC.encodeStart(NbtOps.INSTANCE, course).getOrThrow());
        tag.put("lumps", Codec.LONG.listOf().encodeStart(NbtOps.INSTANCE, lumps.stream().map(BlockPos::asLong).toList()).getOrThrow());
        tag.putLongArray("left", left.stream().mapToLong(Long::longValue).toArray());
        tag.putBoolean("lid", lid);
        tag.putBoolean("torn", torn);
        return tag;
    }

    static Reactor load(CompoundTag tag) {
        Reactor r = new Reactor(BlockPos.of(tag.getLong("source")), Sight.CODEC.parse(NbtOps.INSTANCE, tag.get("sight")).getOrThrow(), BlockPos.of(tag.getLong("home")), tag.getLong("epoch"));
        r.drawn = tag.getInt("drawn");
        r.pushes = tag.getInt("pushes");
        r.course = Course.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("course")).getOrThrow();
        r.lumps = tag.contains("lumps", Tag.TAG_LIST) ? Codec.LONG.listOf().parse(NbtOps.INSTANCE, tag.get("lumps")).getOrThrow().stream().map(BlockPos::of).toList() : List.of();
        for (long chunk : tag.getLongArray("left")) r.left.add(chunk);
        r.lid = tag.getBoolean("lid");
        r.torn = tag.getBoolean("torn");
        return r;
    }

    @Override
    public String toString() {
        return "the reactor at " + source.toShortString() + " in " + new ChunkPos(source);
    }
}
