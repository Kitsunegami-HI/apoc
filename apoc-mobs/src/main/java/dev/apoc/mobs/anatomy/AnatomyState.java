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

    /** Saved form: the core's health, each limb's health and state (in {@link Limb} order), and whether the core broke. */
    private record Saved(float core, List<Float> limbHealth, List<Integer> limbStates, boolean shattered) {
        static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.optionalFieldOf("core", UNTOUCHED).forGetter(Saved::core),
                Codec.FLOAT.listOf().optionalFieldOf("limb_health", List.of()).forGetter(Saved::limbHealth),
                Codec.INT.listOf().optionalFieldOf("limb_states", List.of()).forGetter(Saved::limbStates),
                Codec.BOOL.optionalFieldOf("shattered", false).forGetter(Saved::shattered)
        ).apply(i, Saved::new));
    }

    public static final Codec<AnatomyState> CODEC = Saved.CODEC.xmap(AnatomyState::fromSaved, AnatomyState::toSaved);

    private float core = UNTOUCHED;
    private final float[] limbHealth = {UNTOUCHED, UNTOUCHED, UNTOUCHED, UNTOUCHED};
    private final Limb.State[] limbStates = {Limb.State.INTACT, Limb.State.INTACT, Limb.State.INTACT, Limb.State.INTACT};
    private boolean shattered;
    /** Between the incoming-damage event and the damage event of one hit: where it landed. Not saved. */
    @Nullable Hit pending;
    /** The arrow or bullet that hit it last, and where; null once something else has. Not saved. */
    @Nullable Round last;
    /** Whether the core has rung for the last hit. Not saved. */
    boolean rang;

    /** An arrow or a bullet, by its entity's id: where it landed, and at what game time. */
    record Round(int id, long at, Hit.Where where, @Nullable Limb limb) {}

    /** The core's health now. */
    public float core(Anatomy anatomy) {
        return core < 0 ? anatomy.core().health() : core;
    }

    void setCore(float health) {
        core = Math.max(0, health);
    }

    public float limbHealth(Anatomy anatomy, Limb limb) {
        float h = limbHealth[limb.ordinal()];
        if (h >= 0) return h;
        return anatomy.limbs().map(l -> l.health(limb)).orElse(0F);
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

    public boolean shattered() {
        return shattered;
    }

    void setShattered() {
        shattered = true;
    }

    /** The limb states packed two bits apiece, in {@link Limb} order: what clients need to draw the body. */
    public int limbBits() {
        int bits = 0;
        for (Limb l : Limb.ALL) bits |= limbStates[l.ordinal()].ordinal() << (2 * l.ordinal());
        return bits;
    }

    /** One limb's state out of {@link #limbBits()}. */
    public static Limb.State limbFromBits(int bits, Limb limb) {
        return Limb.State.ALL[(bits >> (2 * limb.ordinal())) & 3];
    }

    private Saved toSaved() {
        List<Float> health = new ArrayList<>(4);
        List<Integer> states = new ArrayList<>(4);
        for (Limb l : Limb.ALL) {
            health.add(limbHealth[l.ordinal()]);
            states.add(limbStates[l.ordinal()].ordinal());
        }
        return new Saved(core, health, states, shattered);
    }

    private static AnatomyState fromSaved(Saved s) {
        AnatomyState state = new AnatomyState();
        state.core = s.core();
        for (int i = 0; i < Math.min(4, s.limbHealth().size()); i++) state.limbHealth[i] = s.limbHealth().get(i);
        for (int i = 0; i < Math.min(4, s.limbStates().size()); i++) {
            int o = s.limbStates().get(i);
            state.limbStates[i] = o >= 0 && o < Limb.State.ALL.length ? Limb.State.ALL[o] : Limb.State.INTACT;
        }
        state.shattered = s.shattered();
        return state;
    }

    @Override
    public String toString() {
        return "AnatomyState[core=" + core + ", limbs=" + Arrays.toString(limbHealth) + " " + Arrays.toString(limbStates)
                + (shattered ? ", shattered" : "") + "]";
    }
}
