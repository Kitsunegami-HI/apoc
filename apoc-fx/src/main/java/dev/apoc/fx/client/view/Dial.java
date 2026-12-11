package dev.apoc.fx.client.view;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import org.slf4j.Logger;

/**
 * A number in a view's file, or the dark's: where it is, what it may be, and what it is when left out. One outside its
 * range is put at the end of it, and logged.
 *
 * @param group    the object in the file that it is in
 * @param decimals how many places after the point make a difference
 */
public record Dial(String group, String name, float min, float max, float standard, int decimals) {
    private static final Logger LOG = LogUtils.getLogger();

    MapCodec<Float> field() {
        return Codec.FLOAT.xmap(this::within, v -> v).optionalFieldOf(name, standard);
    }

    private float within(float v) {
        if (v >= min && v <= max) return v;
        float c = Float.isNaN(v) ? standard : Math.clamp(v, min, max);
        LOG.warn("view: {}.{} {} is outside {}–{}, using {}", group, name, v, min, max, c);
        return c;
    }
}
