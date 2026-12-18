package dev.apoc.companion.client.anim;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.cache.object.GeoBone;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;

/**
 * Plays clips on a companion's bones in layers, one clip per layer at a time. A layer sets only the bones its clip keys,
 * over what the layers below it set (as GeckoLib's controllers do), so a lower-body layer and an upper-body layer can run
 * side by side. Changing a layer's clip, or stopping it, fades over a given time, from the pose it had to the new one.
 */
public final class Animator {
    private static final class Layer {
        final String name;
        Clip clip, previous;
        /** Where the clip and the one fading out are on their own clocks: {@code (now - started) * speed}. */
        float started, previousStarted, switched, fade;
        float speed = 1, previousSpeed = 1;
        boolean stopping;

        float time(float now) {
            return (now - started) * speed;
        }

        float previousTime(float now) {
            return (now - previousStarted) * previousSpeed;
        }

        Layer(String name) {
            this.name = name;
        }
    }

    private final List<Layer> layers = new ArrayList<>();
    private final float[] a = new float[3], b = new float[3];

    /** Layers in the order they apply, lowest first. */
    public Animator(String... layerNames) {
        for (String n : layerNames) layers.add(new Layer(n));
    }

    /** Plays {@code clip} on the layer from {@code now} (seconds), fading in over {@code fade}; a clip already playing keeps on. */
    public void play(String layerName, Clip clip, float fade, float now) {
        play(layerName, clip, fade, now, 0);
    }

    /**
     * Plays {@code clip} from {@code at} seconds into it (to keep in step with another layer), fading in over {@code fade};
     * a clip already playing keeps on, where it is.
     */
    public void play(String layerName, Clip clip, float fade, float now, float at) {
        Layer l = layer(layerName);
        if (l.clip == clip && !l.stopping) return;
        start(l, clip, fade, now, at);
    }

    /** Plays {@code clip} from its start though it is already playing (a round fired, each from the top). */
    public void restart(String layerName, Clip clip, float fade, float now) {
        start(layer(layerName), clip, fade, now, 0);
    }

    private static void start(Layer l, Clip clip, float fade, float now, float at) {
        // From what it was showing: if it was stopping, the clip still fading out (and its start) stays as it is.
        if (!l.stopping) {
            l.previous = l.clip;
            l.previousStarted = l.started;
            l.previousSpeed = l.speed;
        }
        l.clip = clip;
        l.speed = 1;
        l.started = now - at;
        l.switched = now;
        l.fade = fade;
        l.stopping = false;
    }

    /**
     * How fast the layer's clip plays from now on (1 as made; a reload made 2 s long, for a gun that takes 3 s, at 2/3), on
     * from where it is.
     */
    public void speed(String layerName, float speed, float now) {
        Layer l = layer(layerName);
        if (l.speed == speed || !(speed > 0)) return;
        float time = l.time(now);
        l.speed = speed;
        l.started = now - time / speed;
    }

    /** How far into its clip the layer is (seconds of the clip), or 0 with none. */
    public float time(String layerName, float now) {
        Layer l = layer(layerName);
        return l.clip == null ? 0 : l.time(now);
    }

    /** Fades the layer out over {@code fade}, back to what the layers below it set. */
    public void stop(String layerName, float fade, float now) {
        Layer l = layer(layerName);
        if (l.clip == null || l.stopping) return;
        l.previous = l.clip;
        l.previousStarted = l.started;
        l.previousSpeed = l.speed;
        l.clip = null;
        l.switched = now;
        l.fade = fade;
        l.stopping = true;
    }

    /** The clip a layer plays, or null. */
    public Clip playing(String layerName) {
        Layer l = layer(layerName);
        return l.stopping ? null : l.clip;
    }

    /** Puts the rig's bones at rest, then lays each layer's pose at {@code now} over them. */
    public void apply(Rig rig, float now) {
        rig.toRest();
        for (Layer l : layers) {
            if (l.clip != null && l.clip.over(l.time(now))) stop(l.name, 0.25F, now);
            float t = l.fade <= 0 ? 1 : Mth.clamp((now - l.switched) / l.fade, 0, 1);
            if (t >= 1) {
                l.previous = null;
                if (l.stopping) l.stopping = false;
            }
            if (l.clip == null && l.previous == null) continue;
            apply(rig, l.previous, l.previousTime(now), l.clip, l.time(now), t);
        }
    }

    private void apply(Rig rig, Clip from, float fromTime, Clip to, float toTime, float t) {
        for (Map.Entry<String, GeoBone> e : rig.bones().entrySet()) {
            Clip.Track f = from == null ? null : from.tracks().get(e.getKey());
            Clip.Track g = to == null ? null : to.tracks().get(e.getKey());
            if (f == null && g == null) continue;
            GeoBone bone = e.getValue();
            float[] rest = rig.rest(e.getKey());
            channel(bone, rest, 0, f == null ? null : f.rotation(), from, fromTime, g == null ? null : g.rotation(), to, toTime, t);
            channel(bone, rest, 1, f == null ? null : f.position(), from, fromTime, g == null ? null : g.position(), to, toTime, t);
            channel(bone, rest, 2, f == null ? null : f.scale(), from, fromTime, g == null ? null : g.scale(), to, toTime, t);
        }
    }

    /** One channel: from what the bone has (or the old clip's value) to the new clip's value (or what the bone has). */
    private void channel(GeoBone bone, float[] rest, int kind, Clip.Channel from, Clip fromClip, float fromTime, Clip.Channel to,
                         Clip toClip, float toTime, float t) {
        if (from == null && to == null) return;
        current(bone, kind, a);
        current(bone, kind, b);
        if (from != null) value(from, fromClip.timeAt(fromTime), rest, kind, a);
        if (to != null) value(to, toClip.timeAt(toTime), rest, kind, b);
        float x = Mth.lerp(t, a[0], b[0]), y = Mth.lerp(t, a[1], b[1]), z = Mth.lerp(t, a[2], b[2]);
        switch (kind) {
            case 0 -> bone.updateRotation(x, y, z);
            case 1 -> bone.updatePosition(x, y, z);
            default -> bone.updateScale(x, y, z);
        }
    }

    private static void current(GeoBone bone, int kind, float[] out) {
        switch (kind) {
            case 0 -> { out[0] = bone.getRotX(); out[1] = bone.getRotY(); out[2] = bone.getRotZ(); }
            case 1 -> { out[0] = bone.getPosX(); out[1] = bone.getPosY(); out[2] = bone.getPosZ(); }
            default -> { out[0] = bone.getScaleX(); out[1] = bone.getScaleY(); out[2] = bone.getScaleZ(); }
        }
    }

    /** A keyframed value in the bone's terms (GeckoLib's): rotation in radians on top of the rest pose, x and y turned the other way. */
    private static void value(Clip.Channel channel, float time, float[] rest, int kind, float[] out) {
        channel.sample(time, out);
        if (kind == 0) {
            out[0] = rest[0] + (float) Math.toRadians(-out[0]);
            out[1] = rest[1] + (float) Math.toRadians(-out[1]);
            out[2] = rest[2] + (float) Math.toRadians(out[2]);
        }
    }

    private Layer layer(String name) {
        for (Layer l : layers) if (l.name.equals(name)) return l;
        throw new IllegalArgumentException("no layer " + name);
    }
}
