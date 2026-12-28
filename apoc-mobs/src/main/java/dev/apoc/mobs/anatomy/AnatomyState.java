package dev.apoc.mobs.anatomy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;

/**
 * One entity's core and limbs as booked so far, kept as a data attachment (saved with the entity). A value below zero
 * has never been hit, so it is full by whatever the entity's {@link Anatomy} says now, and data changes reach it.
 */
public final class AnatomyState {
    private static final float UNTOUCHED = -1;

    /** Saved form: the core's health, each limb's health and state (in {@link Limb} order), whether the core broke or the body burst, and what the core's cover has taken. */
    private record Saved(float core, List<Float> limbHealth, List<Integer> limbStates, boolean shattered, boolean burst, float cover) {
        static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.optionalFieldOf("core", UNTOUCHED).forGetter(Saved::core),
                Codec.FLOAT.listOf().optionalFieldOf("limb_health", List.of()).forGetter(Saved::limbHealth),
                Codec.INT.listOf().optionalFieldOf("limb_states", List.of()).forGetter(Saved::limbStates),
                Codec.BOOL.optionalFieldOf("shattered", false).forGetter(Saved::shattered),
                Codec.BOOL.optionalFieldOf("burst", false).forGetter(Saved::burst),
                Codec.FLOAT.optionalFieldOf("cover", 0F).forGetter(Saved::cover)
        ).apply(i, Saved::new));
    }

    public static final Codec<AnatomyState> CODEC = Saved.CODEC.xmap(AnatomyState::fromSaved, AnatomyState::toSaved);

    private float core = UNTOUCHED;
    private final float[] limbHealth = new float[Limb.ALL.length];
    private final Limb.State[] limbStates = new Limb.State[Limb.ALL.length];
    private boolean shattered;
    private boolean burst;
    /** What the core's cover has taken so far. */
    private float cover;
    /** Between the incoming-damage event and the damage event of one hit: where it landed. Not saved. */
    @Nullable Hit pending;
    /** The arrow or bullet that hit it last, and where; null once something else has. Not saved. */
    @Nullable Round last;
    /** Whether the core has rung for the last hit. Not saved. */
    boolean rang;
    /** The blow that struck it last. Not saved. */
    @Nullable Blow blow;

    /** An arrow or a bullet, by its entity's id: where it landed, and at what game time. */
    record Round(int id, long at, Hit.Where where, @Nullable Limb limb) {}

    /**
     * One blow, and the weight of what has landed of it so far on each part: a shot's pellets, and what of each goes
     * through armour, come one after another. Pellets of a shot have one shooter and flew off in the same tick; anything
     * else that strikes is a blow of its own.
     */
    static final class Blow {
        private final int by;
        private final long flewOff;
        private final float[] weight = new float[Limb.ALL.length + 1];

        Blow(int by, long flewOff) {
            this.by = by;
            this.flewOff = flewOff;
        }

        boolean is(int by, long flewOff) {
            return this.by == by && this.flewOff == flewOff;
        }

        /** Adds {@code more} to what has landed on {@code limb} (null: the trunk), and gives all of it. */
        float add(@Nullable Limb limb, float more) {
            return weight[limb == null ? Limb.ALL.length : limb.ordinal()] += more;
        }

        /** Whether any of it that weighs anything has landed on {@code limb}. */
        boolean struck(Limb limb) {
            return weight[limb.ordinal()] > 0;
        }
    }

    public AnatomyState() {
        Arrays.fill(limbHealth, UNTOUCHED);
        Arrays.fill(limbStates, Limb.State.INTACT);
    }

    /** The core's health now. */
    public float core(Anatomy anatomy) {
        return core < 0 ? anatomy.core().health() : core;
    }

    void setCore(float health) {
        core = Math.max(0, health);
    }

    /** What is left of what is before the core; 0 for nothing. */
    public float cover(Anatomy anatomy) {
        return Math.max(0, anatomy.core().cover() - cover);
    }

    void strikeCover(float damage) {
        cover += damage;
    }

    public float limbHealth(Anatomy anatomy, Limb limb) {
        float h = limbHealth[limb.ordinal()];
        if (h >= 0) return h;
        return anatomy.limbs().map(l -> l.part(limb).health()).orElse(0F);
    }

    void setLimbHealth(Limb limb, float health) {
        limbHealth[limb.ordinal()] = Math.max(0, health);
    }

    public Limb.State limb(Limb limb) {
        return limbStates[limb.ordinal()];
    }

    void setLimb(Limb limb, Limb.State state) {
        limbStates[limb.ordinal()] = state;
    }

    /** Whether the core broke by itself; one that went with the head it was in did not. */
    public boolean shattered() {
        return shattered && limb(Limb.HEAD) != Limb.State.BURST;
    }

    /** Whether the core is gone, one way or another: broken, or off the body with the head it was in, or with all of it. */
    public boolean coreGone() {
        return shattered || burst || limb(Limb.HEAD).gone();
    }

    void setShattered() {
        shattered = true;
    }

    /** Whether a blow to the trunk burst the whole body. */
    public boolean burst() {
        return burst;
    }

    void setBurst() {
        burst = true;
    }

    /** The limb states packed two bits apiece, in {@link Limb} order, and above them whether the body burst: what clients need to draw it. */
    public int limbBits() {
        int bits = burst ? 1 << 2 * Limb.ALL.length : 0;
        for (Limb l : Limb.ALL) bits |= limbStates[l.ordinal()].ordinal() << (2 * l.ordinal());
        return bits;
    }

    /** One limb's state out of {@link #limbBits()}. */
    public static Limb.State limbFromBits(int bits, Limb limb) {
        return Limb.State.ALL[(bits >> (2 * limb.ordinal())) & 3];
    }

    /** Whether the body burst, out of {@link #limbBits()}. */
    public static boolean burstFromBits(int bits) {
        return bits >> 2 * Limb.ALL.length != 0;
    }

    private Saved toSaved() {
        List<Float> health = new ArrayList<>(Limb.ALL.length);
        List<Integer> states = new ArrayList<>(Limb.ALL.length);
        for (Limb l : Limb.ALL) {
            health.add(limbHealth[l.ordinal()]);
            states.add(limbStates[l.ordinal()].ordinal());
        }
        return new Saved(core, health, states, shattered, burst, cover);
    }

    private static AnatomyState fromSaved(Saved s) {
        AnatomyState state = new AnatomyState();
        state.core = s.core();
        for (int i = 0; i < Math.min(Limb.ALL.length, s.limbHealth().size()); i++) state.limbHealth[i] = s.limbHealth().get(i);
        for (int i = 0; i < Math.min(Limb.ALL.length, s.limbStates().size()); i++) {
            int o = s.limbStates().get(i);
            state.limbStates[i] = o >= 0 && o < Limb.State.ALL.length ? Limb.State.ALL[o] : Limb.State.INTACT;
        }
        state.shattered = s.shattered();
        state.burst = s.burst();
        state.cover = s.cover();
        return state;
    }

    @Override
    public String toString() {
        return "AnatomyState[core=" + core + ", limbs=" + Arrays.toString(limbHealth) + " " + Arrays.toString(limbStates)
                + (shattered ? ", shattered" : "") + (burst ? ", burst" : "") + "]";
    }
}
