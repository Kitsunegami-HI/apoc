package dev.apoc.ark.voyage;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * A vote on where the ark goes next, proposed at the chart table: a region of the surface, and what the voyage there
 * burns. Everyone online counts; who has not voted counts against, so it passes only with more than half of those
 * online for it ({@link #passes}), counted at its end. A ballot can be changed until then. Times are the world's game
 * time in ticks, as voyages' are.
 *
 * @param number       which vote this is: each one proposed gets the next number, so a ballot cast for one that is over
 *                     (a button in an old chat line) does not count for the next
 * @param proposer     who proposed it (their ballot is for it from the start)
 * @param proposerName their name, to tell everyone
 * @param regionX      the region proposed
 * @param regionZ      the region proposed
 * @param toX          where in it the ark would moor: its middle
 * @param toZ          where in it the ark would moor: its middle
 * @param fuel         what the voyage would burn, paid as it sets off
 * @param started      the tick it was proposed
 * @param ends         the tick it is counted, if not everyone online has voted before
 * @param ballots      who has voted, and whether for it, in the order they first did
 */
public record VoyageVote(int number, UUID proposer, String proposerName, int regionX, int regionZ, int toX, int toZ, int fuel, long started, long ends,
                         Map<UUID, Boolean> ballots) {
    public VoyageVote {
        ballots = Collections.unmodifiableMap(new LinkedHashMap<>(ballots));
    }

    /** A new vote, the {@code number}th, its proposer's ballot for it. */
    public static VoyageVote propose(int number, UUID proposer, String proposerName, int regionX, int regionZ, int toX, int toZ, int fuel, long now,
                                     int ticks) {
        return new VoyageVote(number, proposer, proposerName, regionX, regionZ, toX, toZ, fuel, now, now + ticks, Map.of(proposer, true));
    }

    /** The same vote with {@code voter}'s ballot, for it or against, in place of any they cast before. */
    public VoyageVote with(UUID voter, boolean yes) {
        Map<UUID, Boolean> next = new LinkedHashMap<>(ballots);
        next.put(voter, yes);
        return new VoyageVote(number, proposer, proposerName, regionX, regionZ, toX, toZ, fuel, started, ends, next);
    }

    /** How many must be for it out of {@code online} for it to pass: more than half. */
    public static int needed(int online) {
        return online / 2 + 1;
    }

    /** Whether {@code yes} of {@code online} is more than half: exactly half is not. */
    public static boolean passes(int yes, int online) {
        return yes * 2 > online;
    }

    /** How the vote stands among {@code online}: ballots of those no longer online do not count. */
    public record Tally(int yes, int no, int online) {
        /** Those online who have not voted: counted against. */
        public int abstained() {
            return online - yes - no;
        }

        public boolean passes() {
            return VoyageVote.passes(yes, online);
        }

        /**
         * Whether everyone online has voted, and someone is: nothing but a newcomer can change it now. With nobody online
         * (a server just restarted) it is not: the vote waits for its time.
         */
        public boolean complete() {
            return online > 0 && abstained() == 0;
        }
    }

    public Tally tally(Collection<UUID> online) {
        int yes = 0, no = 0;
        for (UUID id : online) {
            Boolean ballot = ballots.get(id);
            if (ballot == null) continue;
            if (ballot) yes++;
            else no++;
        }
        return new Tally(yes, no, online.size());
    }

    /** {@code voter}'s ballot: true for, false against, null if they have not voted. */
    public @Nullable Boolean ballot(UUID voter) {
        return ballots.get(voter);
    }

    // ---- Saving.

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("number", number);
        tag.putUUID("proposer", proposer);
        tag.putString("proposer_name", proposerName);
        tag.putIntArray("region", new int[] {regionX, regionZ});
        tag.putIntArray("to", new int[] {toX, toZ});
        tag.putInt("fuel", fuel);
        tag.putLong("started", started);
        tag.putLong("ends", ends);
        ListTag list = new ListTag();
        ballots.forEach((voter, yes) -> {
            CompoundTag b = new CompoundTag();
            b.putUUID("voter", voter);
            b.putBoolean("yes", yes);
            list.add(b);
        });
        tag.put("ballots", list);
        return tag;
    }

    /** The vote saved as {@code tag}; null if it is not one. */
    public static @Nullable VoyageVote load(CompoundTag tag) {
        int[] region = tag.getIntArray("region"), to = tag.getIntArray("to");
        if (!tag.hasUUID("proposer") || region.length != 2 || to.length != 2) return null;
        Map<UUID, Boolean> ballots = new LinkedHashMap<>();
        for (Tag t : tag.getList("ballots", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            if (b.hasUUID("voter")) ballots.put(b.getUUID("voter"), b.getBoolean("yes"));
        }
        return new VoyageVote(tag.getInt("number"), tag.getUUID("proposer"), tag.getString("proposer_name"), region[0], region[1], to[0], to[1], tag.getInt("fuel"),
                tag.getLong("started"), tag.getLong("ends"), ballots);
    }
}
