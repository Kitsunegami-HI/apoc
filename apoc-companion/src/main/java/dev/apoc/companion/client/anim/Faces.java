package dev.apoc.companion.client.anim;

import java.util.List;
import javax.annotation.Nullable;

/**
 * What her clips do to her face (the companion spec, 表情), for playing faces, blinks and talk over one another: which
 * clips key her face's old bones (the action clips with an expression of their own, her blink and talk), whether a face
 * has her eyes shut, and which mouth it shows.
 */
public final class Faces {
    /** Her open eyes and their lids: what her blink keys. */
    static final List<String> EYES = List.of("RightEye", "LeftEye", "RightLid", "LeftLid");
    /** And her everyday mouth and its open one: what her talk keys. */
    static final List<String> MOUTH = List.of("SmileSoft", "SmileOpen");

    private Faces() {}

    /** Whether {@code clip} makes a face of its own (keys her eyes or her mouth): a face layer steps aside for it. */
    public static boolean keysFace(@Nullable Clip clip) {
        return keysEyes(clip) || keys(clip, MOUTH);
    }

    /** Whether {@code clip} moves her eyes or lids (a blink over it would undo it). */
    public static boolean keysEyes(@Nullable Clip clip) {
        return keys(clip, EYES);
    }

    /** Whether {@code clip} moves her everyday mouth (her talk over it would undo it). */
    public static boolean keysMouth(@Nullable Clip clip) {
        return keys(clip, MOUTH);
    }

    private static boolean keys(@Nullable Clip clip, List<String> bones) {
        if (clip == null) return false;
        for (String b : bones) if (clip.tracks().containsKey(b)) return true;
        return false;
    }

    /** Whether face {@code clip}, {@code seconds} into playing it, has her eyes shut (her open eye scaled to nothing). */
    public static boolean shut(@Nullable Clip clip, float seconds) {
        return scale(clip, "RightEye", seconds) < 0.5F;
    }

    /**
     * The mouth face {@code clip} shows {@code seconds} into playing it in place of her everyday one: the bone under her
     * {@code Mouth} it scales up (her mouth's bones are {@code Mouth<Name>}); null when she has her everyday mouth.
     */
    public static @Nullable String mouth(@Nullable Clip clip, float seconds) {
        if (clip == null || scale(clip, "SmileSoft", seconds) >= 0.5F) return null;
        for (String bone : clip.tracks().keySet()) {
            if (bone.startsWith("Mouth") && bone.length() > 5 && scale(clip, bone, seconds) >= 0.5F) return bone;
        }
        return null;
    }

    /** The scale {@code clip} gives {@code bone} at {@code seconds} (its x), or 1 where it does not scale it. */
    static float scale(@Nullable Clip clip, String bone, float seconds) {
        if (clip == null) return 1;
        Clip.Track t = clip.tracks().get(bone);
        if (t == null || t.scale() == null) return 1;
        float[] v = new float[3];
        t.scale().sample(clip.timeAt(seconds), v);
        return v[0];
    }
}
