package dev.apoc.companion.brain;

import dev.apoc.companion.room.Room;
import dev.apoc.companion.squad.Order;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * A way in through a door or wall under way, for one order of one player's (design doc: 实际做法：突入). Its stages:
 * <ol>
 *   <li>{@link Phase#STACK}: to their places against the wall either side of it (and, for a charge, one sticks it on and
 *   they back off), waiting for the word;</li>
 *   <li>{@link Phase#READY}: in place, waiting for it; {@link Phase#COUNT}: the countdown;</li>
 *   <li>{@link Phase#ACT}: one opens the door, throws a flashbang in, or sets the charge off;</li>
 *   <li>{@link Phase#BLAST}: the charge going off; {@link Phase#FLASH}: a flashbang in, till it has gone off;</li>
 *   <li>{@link Phase#ENTER}: in, one after another, each to her spot; {@link Phase#IN}: all in, holding.</li>
 * </ol>
 * {@link Breaches} moves it on each round.
 */
public final class Breach {
    /** How they go in: open the door, open it and a flashbang in first, or blow it (a wall, always). */
    public enum Way { OPEN, FLASH, CHARGE }

    public enum Phase { STACK, READY, COUNT, ACT, BLAST, FLASH, ENTER, IN }

    /** What one of them does at the door. */
    public enum Task { OPEN, THROW, PLACE, FIRE }

    /**
     * One's work at the door: the task, where she does it from, the door (or the wall's hole), the charge's cell and kind,
     * where a flashbang is to come down and where each of the squad's eyes will be when it goes off.
     */
    public record Work(Task task, Vec3 at, BlockPos door, Direction out, @Nullable BlockPos charge, boolean c4, @Nullable Vec3 landing,
                       List<Vec3> eyes) {}

    final Order order;
    final UUID leader;
    /** The door's lower cell, or for a wall the wall's cell at the squad's feet, where the hole goes. */
    final BlockPos door;
    final Direction out;
    final boolean wall;
    Way way;
    Phase phase = Phase.STACK;
    long phaseAt, seen;
    /** The word has come; it was his own doing (he opened the door, set the charge off, threw a flashbang in). */
    boolean word, byHand;
    long goAt;
    /** Who says the countdown and the go. */
    @Nullable UUID caller;
    /** The door was open when last looked at; one of them opened it. */
    boolean wasOpen, weOpened;
    // the charge
    @Nullable BlockPos charge;
    boolean c4, placed, fired;
    long firedAt;
    @Nullable Blast blast;
    final List<BlockPos> hole = new ArrayList<>();
    @Nullable UUID placer, thrower, opener;
    // The actual installer, distinct from whoever takes over the firing task.
    @Nullable UUID installedBy;
    // a flashbang
    @Nullable Projectile flash;
    boolean flashed;
    long throwSince = Long.MIN_VALUE / 2;
    /** Who goes in, in order; who stays out covering the way they came; each one's place by the door. */
    List<UUID> in = List.of(), outside = List.of();
    final Map<UUID, BlockPos> places = new HashMap<>();
    /** Each one's place in the stack, from the door: how long after the first she goes in. */
    final Map<UUID, Integer> rank = new HashMap<>();
    /** The places either side of the door, nearest first by turns; the places to back off to from a charge. */
    List<BlockPos> stack = List.of(), safe = List.of();
    long enterAt = Long.MIN_VALUE / 2;
    /** When each set off going in. */
    final Map<UUID, Long> started = new HashMap<>();
    /** Where each goes in to and faces. */
    final Map<UUID, Vec3> spots = new HashMap<>();
    final Map<UUID, Float> ways = new HashMap<>();
    @Nullable Room room;
    boolean saidNoItem;
    // clearing
    /** The room has been called clear; who has called her side, and which side each corner is (+1 her left facing in). */
    boolean clear;
    final java.util.Set<UUID> sides = new java.util.HashSet<>();
    final Map<UUID, Integer> cornerSide = new HashMap<>();
    /** Since when each has held her spot; since when the room has been quiet; when all were in. */
    final Map<UUID, Long> atSince = new HashMap<>();
    long quietSince = Long.MIN_VALUE / 2, inAt = Long.MIN_VALUE / 2;
    /** When they began going in. */
    long entryAt = Long.MIN_VALUE / 2;
    /** Who watches which other way into the room. */
    final Map<UUID, Room.Opening> watching = new HashMap<>();
    final Map<UUID, Work> work = new HashMap<>();

    Breach(Order order, UUID leader, BlockPos door, Direction out, boolean wall, Way way, long now) {
        this.order = order;
        this.leader = leader;
        this.door = door.immutable();
        this.out = out;
        this.wall = wall;
        this.way = way;
        this.phaseAt = now;
    }

    void phase(Phase phase, long now) {
        this.phase = phase;
        this.phaseAt = now;
    }

    // --- for tests and the screen

    public Phase phase() {
        return phase;
    }

    public Way way() {
        return way;
    }

    public BlockPos door() {
        return door;
    }

    public Direction out() {
        return out;
    }

    public boolean word() {
        return word;
    }

    public @Nullable BlockPos charge() {
        return charge;
    }

    public boolean c4() {
        return c4;
    }

    public List<UUID> in() {
        return in;
    }

    public List<UUID> outside() {
        return outside;
    }

    public List<BlockPos> stack() {
        return stack;
    }

    public List<BlockPos> safe() {
        return safe;
    }

    public @Nullable Room room() {
        return room;
    }

    public @Nullable UUID placer() {
        return placer;
    }

    public @Nullable UUID thrower() {
        return thrower;
    }

    public @Nullable Projectile flash() {
        return flash;
    }

    public @Nullable Vec3 spot(UUID her) {
        return spots.get(her);
    }

    /** Whether the room has been called clear. */
    public boolean clear() {
        return clear;
    }

    /** The other way into the room {@code her} watches; null for none. */
    public @Nullable Room.Opening watching(UUID her) {
        return watching.get(her);
    }

    /** What it is about, in a line, for tests' messages. */
    public String describe() {
        StringBuilder s = new StringBuilder(phase + " " + way + (word ? " word" : "") + (byHand ? " by hand" : "") + " door " + door.toShortString());
        for (UUID id : in) {
            String n = id.toString().substring(0, 4);
            s.append(" | ").append(n).append(" place ").append(places.get(id) == null ? null : places.get(id).toShortString());
            Vec3 at = spots.get(id);
            if (at != null) s.append(" spot ").append(String.format("%.1f,%.1f", at.x, at.z));
            Work w = work.get(id);
            if (w != null) s.append(" ").append(w.task());
        }
        if (room != null) s.append(" room ").append(room.size()).append(room.hall() ? " hall" : "");
        return s.toString();
    }

    /** Where {@code her} waits now: her place by the door, or outside; null for none. */
    public @Nullable BlockPos place(UUID her) {
        return places.get(her);
    }
}
