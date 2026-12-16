package dev.apoc.companion.client.anim;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;

/**
 * One animation of a Bedrock animation file as Blockbench exports it: per bone, keyframes for rotation (degrees),
 * position and scale. Values are plain numbers; Molang expressions are not read (none of our models use them).
 */
public final class Clip {
    /** What happens at the end. */
    public enum Loop { ONCE, LOOP, HOLD }

    /** A channel's keyframes: times in seconds, a value before and after each (equal unless the file splits them). */
    public record Channel(float[] times, float[][] pre, float[][] post, Lerp[] lerp) {
        /** The value at {@code t} seconds. */
        public void sample(float t, float[] out) {
            int n = times.length;
            if (t <= times[0] || n == 1) {
                copy(t <= times[0] ? pre[0] : post[0], out);
                return;
            }
            if (t >= times[n - 1]) {
                copy(post[n - 1], out);
                return;
            }
            int i = 0;
            while (t >= times[i + 1]) i++;
            float span = times[i + 1] - times[i];
            float f = span <= 0 ? 1 : (t - times[i]) / span;
            if (lerp[i] == Lerp.STEP) {
                copy(post[i], out);
                return;
            }
            float[] a = post[i], b = pre[i + 1];
            if (lerp[i] == Lerp.CATMULLROM || lerp[i + 1] == Lerp.CATMULLROM) {
                float[] before = i > 0 ? post[i - 1] : a, after = i + 2 < n ? pre[i + 2] : b;
                for (int k = 0; k < 3; k++) out[k] = catmullRom(f, before[k], a[k], b[k], after[k]);
            } else {
                for (int k = 0; k < 3; k++) out[k] = Mth.lerp(f, a[k], b[k]);
            }
        }

        private static void copy(float[] v, float[] out) {
            out[0] = v[0];
            out[1] = v[1];
            out[2] = v[2];
        }

        private static float catmullRom(float f, float p0, float p1, float p2, float p3) {
            return 0.5F * (2 * p1 + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f * f + (-p0 + 3 * p1 - 3 * p2 + p3) * f * f * f);
        }
    }

    public enum Lerp { LINEAR, CATMULLROM, STEP }

    /** A bone's channels; null where the clip does not key it. */
    public record Track(Channel rotation, Channel position, Channel scale) {}

    private final String name;
    private final float length;
    private final Loop loop;
    private final Map<String, Track> tracks;

    Clip(String name, float length, Loop loop, Map<String, Track> tracks) {
        this.name = name;
        this.length = length;
        this.loop = loop;
        this.tracks = tracks;
    }

    public String name() {
        return name;
    }

    /** Its length in seconds. */
    public float length() {
        return length;
    }

    public Loop loop() {
        return loop;
    }

    public Map<String, Track> tracks() {
        return tracks;
    }

    /** The time into the clip after {@code seconds} of playing it. */
    public float timeAt(float seconds) {
        if (length <= 0) return 0;
        return loop == Loop.LOOP ? seconds % length : Math.min(seconds, length);
    }

    /** Whether a clip that plays once is over after {@code seconds}. */
    public boolean over(float seconds) {
        return loop == Loop.ONCE && seconds >= length;
    }

    /** The clips of a Bedrock animation file's {@code animations} object. */
    public static Map<String, Clip> read(JsonObject file) {
        Map<String, Clip> clips = new LinkedHashMap<>();
        JsonObject animations = file.getAsJsonObject("animations");
        for (Map.Entry<String, JsonElement> entry : animations.entrySet()) {
            JsonObject json = entry.getValue().getAsJsonObject();
            Map<String, Track> tracks = new LinkedHashMap<>();
            float last = 0;
            JsonObject bones = json.has("bones") ? json.getAsJsonObject("bones") : new JsonObject();
            for (Map.Entry<String, JsonElement> bone : bones.entrySet()) {
                JsonObject channels = bone.getValue().getAsJsonObject();
                Channel rotation = channel(channels.get("rotation")), position = channel(channels.get("position")), scale = channel(channels.get("scale"));
                for (Channel c : new Channel[] {rotation, position, scale}) {
                    if (c != null) last = Math.max(last, c.times()[c.times().length - 1]);
                }
                tracks.put(bone.getKey(), new Track(rotation, position, scale));
            }
            float length = json.has("animation_length") ? json.get("animation_length").getAsFloat() : last;
            Loop loop = Loop.ONCE;
            if (json.has("loop")) {
                JsonElement l = json.get("loop");
                if (l.isJsonPrimitive() && l.getAsJsonPrimitive().isBoolean()) loop = l.getAsBoolean() ? Loop.LOOP : Loop.ONCE;
                else if ("hold_on_last_frame".equals(l.getAsString())) loop = Loop.HOLD;
            }
            clips.put(entry.getKey(), new Clip(entry.getKey(), length, loop, Map.copyOf(tracks)));
        }
        return clips;
    }

    private static Channel channel(JsonElement json) {
        if (json == null) return null;
        if (!json.isJsonObject() || isVector(json.getAsJsonObject())) {
            float[] v = vector(json);
            return new Channel(new float[] {0}, new float[][] {v}, new float[][] {v}, new Lerp[] {Lerp.LINEAR});
        }
        List<Map.Entry<Float, JsonElement>> frames = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : json.getAsJsonObject().entrySet()) frames.add(Map.entry(Float.parseFloat(e.getKey()), e.getValue()));
        frames.sort(Map.Entry.comparingByKey());
        int n = frames.size();
        float[] times = new float[n];
        float[][] pre = new float[n][], post = new float[n][];
        Lerp[] lerp = new Lerp[n];
        for (int i = 0; i < n; i++) {
            times[i] = frames.get(i).getKey();
            JsonElement v = frames.get(i).getValue();
            lerp[i] = Lerp.LINEAR;
            if (v.isJsonObject() && !isVector(v.getAsJsonObject())) {
                JsonObject o = v.getAsJsonObject();
                post[i] = vector(o.has("post") ? o.get("post") : o.get("pre"));
                pre[i] = o.has("pre") ? vector(o.get("pre")) : post[i];
                if (o.has("lerp_mode")) lerp[i] = switch (o.get("lerp_mode").getAsString()) {
                    case "catmullrom" -> Lerp.CATMULLROM;
                    case "step" -> Lerp.STEP;
                    default -> Lerp.LINEAR;
                };
            } else {
                pre[i] = post[i] = vector(v);
            }
        }
        return new Channel(times, pre, post, lerp);
    }

    private static boolean isVector(JsonObject o) {
        return o.has("vector");
    }

    private static float[] vector(JsonElement json) {
        if (json.isJsonObject()) json = json.getAsJsonObject().get("vector");
        if (json.isJsonArray()) {
            JsonArray a = json.getAsJsonArray();
            if (a.size() == 1) {
                float v = number(a.get(0));
                return new float[] {v, v, v};
            }
            return new float[] {number(a.get(0)), number(a.get(1)), number(a.get(2))};
        }
        float v = number(json);
        return new float[] {v, v, v};
    }

    private static float number(JsonElement json) {
        String text = json.getAsString().trim();
        try {
            return Float.parseFloat(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("not a number (Molang is not read): " + text, e);
        }
    }
}
