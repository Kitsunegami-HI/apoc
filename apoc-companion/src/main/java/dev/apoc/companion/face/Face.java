package dev.apoc.companion.face;

import java.util.Locale;

/**
 * Her faces (the companion spec, 表情): each is a looping clip {@code face_<name>} in her animation file that shows the
 * parts of her face it wants (eyes, lids, brows, mouth, blush, marks, her ears) over her everyday face. Which one she wears
 * is decided on the server ({@link Mood}) and synced; her clients play it on the face layer.
 */
public enum Face {
    DEFAULT, HAPPY, CONTENT, SMUG, GREEDY, FOCUS, ALERT, ANGRY, PAIN, FLASHED, WORRIED, SAD, FLUSTERED, SLEEPY, OUT, PUZZLED,
    LISTEN(PUZZLED), PRAISE(HAPPY), STARTLED(ALERT), WELCOME(HAPPY), WAIT(SAD), COLLECT(GREEDY), PECKISH(CONTENT);

    private final Face fallback;

    Face() { this.fallback = this; }
    Face(Face fallback) { this.fallback = fallback; }

    /** Expressive variants can be absent on earlier models. */
    public Face fallback() { return fallback; }

    /**
     * The clip that is always on, under everything: it scales every part of her face that is hidden by default to nothing
     * (generated from the parts hidden in her Blockbench project).
     */
    public static final String REST = "face_rest";

    private static final Face[] ALL = values();

    /** Its clip's name. */
    public String clip() {
        return "face_" + name().toLowerCase(Locale.ROOT);
    }

    public static Face of(int ordinal) {
        return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : DEFAULT;
    }
}
