package dev.apoc.raid.supply;

import java.util.Arrays;
import java.util.OptionalInt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;

/**
 * When survivors' supplies come by themselves: twice a round, at a time drawn as the round begins, there is a chance of
 * one. A roll that comes due while nobody is outside waits until somebody is: it is neither spent on an empty map nor
 * lost. A round is from one refresh of the map to the next. In active ticks, like the surge; kept with the world, so
 * loading it neither rolls again nor forgets a roll.
 */
public final class DropSchedule {
    public static final int ROLLS = 2;

    /** Which round this is, from 1; 0 before the first look. */
    private int round;
    /** The surges that had ended as it began, and when it did. */
    private long epoch;
    private long startedAt;
    private final long[] due = new long[ROLLS];
    private final boolean[] done = new boolean[ROLLS];

    /**
     * Begins a new round if the last is over.
     *
     * @param epoch  how many surges have ended
     * @param surges whether they come; if not, a round ends after its minutes
     * @return whether one began
     */
    public boolean look(long now, long epoch, boolean surges, SupplyRules rules, RandomSource random) {
        boolean over = round == 0 || (surges ? epoch != this.epoch : now - startedAt >= SupplyRules.ticks(rules.roundMinutes()));
        if (!over) return false;
        round++;
        this.epoch = epoch;
        startedAt = now;
        due[0] = now + between(rules.firstFrom(), rules.firstTo(), random);
        due[1] = now + between(rules.secondFrom(), rules.secondTo(), random);
        Arrays.fill(done, false);
        return true;
    }

    private static long between(double from, double to, RandomSource random) {
        return SupplyRules.ticks(from + (Math.max(from, to) - from) * random.nextDouble());
    }

    /** The first roll that is due and not yet made. */
    public OptionalInt due(long now) {
        for (int i = 0; i < ROLLS; i++) if (!done[i] && now >= due[i]) return OptionalInt.of(i);
        return OptionalInt.empty();
    }

    /** Makes roll {@code i}, once and for all this round: whether there is a drop. */
    public boolean roll(int i, SupplyRules rules, RandomSource random) {
        done[i] = true;
        double chance = rules.chance() + rules.chanceSpread() * (2 * random.nextDouble() - 1);
        return random.nextDouble() < chance;
    }

    public int round() {
        return round;
    }

    /** The active tick roll {@code i} is due at. */
    public long dueAt(int i) {
        return due[i];
    }

    public boolean done(int i) {
        return done[i];
    }

    void load(CompoundTag tag) {
        round = tag.getInt("round");
        epoch = tag.getLong("epoch");
        startedAt = tag.getLong("started_at");
        long[] at = tag.getLongArray("due");
        byte[] made = tag.getByteArray("done");
        // Something missing: the round is drawn anew.
        if (at.length != ROLLS || made.length != ROLLS) {
            round = 0;
            return;
        }
        for (int i = 0; i < ROLLS; i++) {
            due[i] = at[i];
            done[i] = made[i] != 0;
        }
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("round", round);
        tag.putLong("epoch", epoch);
        tag.putLong("started_at", startedAt);
        tag.putLongArray("due", due);
        byte[] made = new byte[ROLLS];
        for (int i = 0; i < ROLLS; i++) made[i] = (byte) (done[i] ? 1 : 0);
        tag.putByteArray("done", made);
        return tag;
    }
}
