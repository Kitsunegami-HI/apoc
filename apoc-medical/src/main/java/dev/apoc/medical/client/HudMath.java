package dev.apoc.medical.client;

import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodyState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** The body HUD's arithmetic, kept apart from the drawing so it can be tested without a client. */
public final class HudMath {
    private static final int WORDS_PER_LINE = 3;

    private HudMath() {}

    /**
     * Where something at ({@code dx}, {@code dz}) from the player is, in degrees from straight ahead: 0 ahead, positive
     * to the right, ±180 behind. {@code yaw} is the player's (vanilla: 0 faces south, and it grows turning right).
     */
    public static float bearing(double dx, double dz, float yaw) {
        float toward = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        return Mth.wrapDegrees(toward - yaw);
    }

    /**
     * A part's colour, ARGB: dark grey when disabled, dark red for a lethally wounded chest and a limb that is off, red to orange to yellow by
     * how full it is while heavily hurt, green fading to yellow-green while lightly hurt. {@code colorBlind}: the same
     * scale from sky blue through yellow and orange to magenta instead, which those who confuse red and green can tell
     * apart (#131).
     */
    public static int partColor(BodyState.PartState part, boolean lethalChest, boolean colorBlind) {
        if (lethalChest) return colorBlind ? 0xFF5A0830 : 0xFF7A1010;
        if (part.severed()) return colorBlind ? 0xFF5A0830 : 0xFF7A1010;
        if (part.disabled()) return 0xFF303030;
        float f = Mth.clamp(part.hp() / Math.max(part.max(), 1e-3f), 0, 1);
        if (part.heavy()) {
            float t = Math.min(1, f / 0.5f);
            return colorBlind ? lerp(0xFFB0186A, 0xFFE08020, t) : lerp(0xFFC02020, 0xFFE0A020, t);
        }
        float t = Mth.clamp((f - 0.5f) / 0.5f, 0, 1);
        return colorBlind ? lerp(0xFFE8D040, 0xFF3C9CD8, t) : lerp(0xFFC8C830, 0xFF40B040, t);
    }

    /** How much of a part's bar its health fills, 0–1: the bar stands for its whole maximum, before surgery off a bed took any. */
    public static float filled(BodyState.PartState part) {
        return Mth.clamp(part.hp() / Math.max(part.full(), 1e-3f), 0, 1);
    }

    /** The share of a part's bar surgery off a surgery bed took, 0–1, drawn at its end as out of reach; 0 for none. */
    public static float lostShare(BodyState.PartState part) {
        return part.reduced() ? Mth.clamp(1 - part.max() / Math.max(part.full(), 1e-3f), 0, 1) : 0;
    }

    /** What is left of a part's maximum, in whole percent of its whole one; 100 for all of it. */
    public static int keptPercent(BodyState.PartState part) {
        return Math.round(100 * (1 - lostShare(part)));
    }

    /** How bad the pain feels, in words: 0 none, 1 mild (from 1), 2 moderate (from 3), 3 severe (from 6). */
    public static int painLevel(float pain) {
        if (pain >= 6) return 3;
        if (pain >= 3) return 2;
        if (pain >= 1) return 1;
        return 0;
    }

    /**
     * How dark the edge of sight is, 0–1: the strongest of a heavily hurt head, drowsiness, faintness and being
     * down. Steady, never flashing (photosensitivity rules, design doc: apoc-fx).
     */
    public static float vignette(BodyState state) {
        if (state.down().unconscious() || state.down().faintSeconds() > 0) return 0.92f;
        BodyState.PartState head = state.parts().getFirst();
        float v = head.heavy() ? 0.45f : 0;
        if (state.pain() >= 1f) v = Math.max(v, Math.min(0.45f, state.pain() * 0.07f));
        BodyState.Symptoms symptoms = state.feel().symptoms();
        v = Math.max(v, Math.min(1, symptoms.drowsy()) * 0.5f);
        int drowsiness = symptoms.level(Symptom.DROWSINESS);
        if (drowsiness > 0) v = Math.max(v, drowsiness >= Symptom.BAD ? 0.55f : 0.3f);
        if (symptoms.level(Symptom.FAINTNESS) > 0) v = Math.max(v, 0.6f);
        if (state.downed()) v = Math.max(v, 0.7f);
        return Mth.clamp(v, 0, 1);
    }

    /** How much frost at the edge of sight, 0–1: the chills, more of it badly. */
    public static float frost(BodyState.Symptoms symptoms) {
        int chills = symptoms.level(Symptom.CHILLS);
        return chills == 0 ? 0 : chills >= Symptom.BAD ? 0.8f : 0.4f;
    }

    /** What the player feels, in words, a few to a line. */
    public static List<Component> symptomLines(BodyState.Symptoms symptoms) {
        List<Component> lines = new ArrayList<>();
        int words = 0;
        for (Map.Entry<Symptom, Integer> e : symptoms.felt().entrySet()) {
            Component word = Component.translatable(e.getKey().nameKey(e.getValue()));
            if (words++ % WORDS_PER_LINE == 0) lines.add(word);
            else lines.add(Component.translatable("apoc_medical.symptoms", lines.removeLast(), word));
        }
        return lines;
    }

    /**
     * How many GUI pixels one pixel of the figure's sprites covers: the configured {@code hudScale}, rounded so that it
     * covers a whole number of screen pixels (at least one), which keeps the pixel art sharp at every GUI scale.
     */
    public static float texelScale(double guiScale, double hudScale) {
        long screenPixels = Math.max(1, Math.round(guiScale * hudScale));
        return (float) (screenPixels / guiScale);
    }

    /**
     * {@link #texelScale}, made smaller (a screen pixel per sprite pixel at a time, never below one) until a panel
     * {@code height} sprite pixels tall fits in {@code room} GUI pixels.
     */
    public static float figureScale(double guiScale, double hudScale, int height, double room) {
        long screenPixels = Math.max(1, Math.round(guiScale * hudScale));
        while (screenPixels > 1 && height * screenPixels / guiScale > room) screenPixels--;
        return (float) (screenPixels / guiScale);
    }

    /** A mark on the figure: a kind of wound on a part, treated once every wound of that kind there is. */
    public record Mark(ResourceLocation injury, boolean treated) {}

    /**
     * A part's marks, one per kind of wound on it, at most {@code max}: the kinds still to be treated first, then by the
     * order they first appear.
     */
    public static List<Mark> marks(BodyState.PartState part, int max) {
        if (part.wounds().isEmpty() || max <= 0) return List.of();
        // A part has a handful of wounds at most, so a scan beats a map.
        List<Mark> out = new ArrayList<>(part.wounds().size());
        for (BodyState.WoundState w : part.wounds()) {
            int at = -1;
            for (int i = 0; i < out.size(); i++) if (out.get(i).injury().equals(w.injury())) at = i;
            if (at >= 0) {
                if (!w.treated() && out.get(at).treated()) out.set(at, new Mark(w.injury(), false));
            } else {
                out.add(new Mark(w.injury(), w.treated()));
            }
        }
        out.sort(Comparator.comparing(Mark::treated));
        return out.size() > max ? List.copyOf(out.subList(0, max)) : out;
    }

    /** Seconds as m:ss. */
    public static String clock(int seconds) {
        seconds = Math.max(0, seconds);
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** Longer than this, in seconds, nobody lies out cold of itself: a story has laid them there until they are helped up. */
    static final int UNTIL_WOKEN = 3600;

    /** What is said of one out cold: for how long yet, or, laid there until they are helped up, that. */
    static Component fainted(int seconds) {
        return seconds > UNTIL_WOKEN ? Component.translatable("apoc_medical.hud.fainted.until_woken") : Component.translatable("apoc_medical.hud.fainted", clock(seconds));
    }

    /** The colour of the bars for being got up and getting someone up, ARGB. */
    public static final int BAR = 0xFF40C040;

    /** A treated wound's colour on the HUD, ARGB. */
    public static final int TREATED = 0xFF909090;

    /** An injury's colour on the HUD, ARGB, by id; grey for one it does not know. */
    public static int injuryColor(ResourceLocation injury) {
        return switch (injury.getPath()) {
            case "light_bleed" -> 0xFFE05050;
            case "heavy_bleed" -> 0xFFA00000;
            case "hemorrhage" -> 0xFFD00010;
            case "fracture" -> 0xFFF0F0E0;
            case "burn" -> 0xFFF08020;
            case "pain", "stump_pain" -> 0xFFB070E0;
            default -> 0xFFA0A0A0;
        };
    }

    static int lerp(int a, int b, float t) {
        int r = (int) Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF);
        int bl = (int) Mth.lerp(t, a & 0xFF, b & 0xFF);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }
}
