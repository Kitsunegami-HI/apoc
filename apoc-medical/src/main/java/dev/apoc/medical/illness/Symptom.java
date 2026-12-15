package dev.apoc.medical.illness;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * What being ill feels like: the one set of words all illnesses share (design doc, medical: M2.5), so that the same
 * complaint may be any of several. Each comes mild (1) or bad (2). What they do is in {@link Suffering}.
 */
public enum Symptom implements StringRepresentable {
    /** The edge of sight reddish and throbbing. */
    FEVER("fever"),
    /** Slow; bad, weak in everything and unable to sprint. */
    WEAKNESS("weakness"),
    /** The view swaying; bad, tilting and seen double. */
    DIZZINESS("dizziness"),
    /** Food gives half; bad, vomiting now and then. */
    NAUSEA("nausea"),
    COUGH("cough"),
    TREMOR("tremor"),
    /** Adds to the pain, as wounds do, and is felt as that alone. */
    ACHES("aches"),
    /** The edge of sight dark. */
    FAINTNESS("faintness"),
    /** The heart falters now and then. */
    PALPITATIONS("palpitations"),
    GRAY_SKIN("gray_skin"),
    /** Specks and streaks of light that are not there: radiation. */
    LIGHTS("lights"),
    /** Everything in black and white: the infection's last. */
    COLORLESS("colorless"),
    /** Pain. With the two below, what gives radiation away in the end. */
    BURNING_SKIN("burning_skin"),
    /** Bleeds open by themselves, now and then. */
    BLEEDING("bleeding"),
    /** Less health to have. */
    FRAILTY("frailty"),
    /** Frost at the edge of sight: the cold. */
    CHILLS("chills"),
    /** The edge of sight dark, as a drowsy drug makes it. */
    DROWSINESS("drowsiness"),
    /** Crystals growing on the skin: what gives miasma away in the end. */
    CRYSTALS("crystals");

    public static final int MILD = 1, BAD = 2;
    public static final Codec<Symptom> CODEC = StringRepresentable.fromEnum(Symptom::values);

    private final String id;

    Symptom(String id) {
        this.id = id;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    /** The translation key of what the player is told: {@code apoc_medical.symptom.<id>.<level>}. */
    public String nameKey(int level) {
        return "apoc_medical.symptom." + id + "." + level;
    }
}
