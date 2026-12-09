package dev.apoc.fx.client.atmosphere;

import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.atmosphere.AtmosphereMix;
import dev.apoc.fx.atmosphere.AtmosphereProfile;
import dev.apoc.fx.atmosphere.Ramp;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * The atmospheres on this client, by source: each source's current profile and its strength on the way to a target
 * ({@link Ramp}), plus profiles it has moved off that are still fading out. All of them end with the level: on leaving
 * the world and on a change of dimension (a respawn in the same dimension keeps them).
 */
public final class AtmosphereState {
    private static final class Entry {
        final ResourceLocation profile;
        final AtmosphereOptions options;
        int priority;
        Ramp ramp;

        Entry(ResourceLocation profile, AtmosphereOptions options, int priority, Ramp ramp) {
            this.profile = profile;
            this.options = options;
            this.priority = priority;
            this.ramp = ramp;
        }

        boolean same(ResourceLocation profile, AtmosphereOptions options) {
            return this.profile.equals(profile) && this.options.equals(options);
        }
    }

    private static final class Source {
        @Nullable Entry current;
        final List<Entry> fading = new ArrayList<>();
    }

    private static final Map<ResourceLocation, Source> SOURCES = new LinkedHashMap<>();
    /** The dimension the atmospheres were set in. */
    private static @Nullable ResourceKey<Level> dimension;

    private AtmosphereState() {}

    /** {@code source} puts {@code profile} on, or changes it; a different profile or options cross-fade. */
    public static void set(ResourceLocation source, ResourceLocation profile, float strength, int ticks, int priority, AtmosphereOptions options,
                           double now, @Nullable ResourceKey<Level> in) {
        if (dimension != null && in != null && !dimension.equals(in)) SOURCES.clear();
        dimension = in;
        Source s = SOURCES.computeIfAbsent(source, k -> new Source());
        if (s.current != null && s.current.same(profile, options)) {
            s.current.ramp = s.current.ramp.toward(strength, ticks, now);
            s.current.priority = priority;
            return;
        }
        if (s.current != null) {
            s.current.ramp = s.current.ramp.toward(0, ticks, now);
            s.fading.add(s.current);
        }
        // Coming back to one that is still fading out: from where it is.
        Ramp from = Ramp.at(0);
        for (Iterator<Entry> it = s.fading.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (e.same(profile, options)) {
                from = e.ramp;
                it.remove();
                break;
            }
        }
        s.current = new Entry(profile, options, priority, from.toward(strength, ticks, now));
    }

    /** Moves {@code source}'s strength; with {@code options} that differ, as {@link #set} with the same profile. */
    public static void strength(ResourceLocation source, float strength, int ticks, @Nullable AtmosphereOptions options, double now) {
        Source s = SOURCES.get(source);
        if (s == null || s.current == null) return;
        if (options != null && !options.equals(s.current.options)) {
            set(source, s.current.profile, strength, ticks, s.current.priority, options, now, dimension);
            return;
        }
        s.current.ramp = s.current.ramp.toward(strength, ticks, now);
    }

    /** Fades out {@code source}'s atmosphere, or every source's (null). */
    public static void clear(@Nullable ResourceLocation source, int ticks, double now) {
        for (Map.Entry<ResourceLocation, Source> e : SOURCES.entrySet()) {
            if (source != null && !source.equals(e.getKey())) continue;
            Source s = e.getValue();
            if (s.current == null) continue;
            s.current.ramp = s.current.ramp.toward(0, ticks, now);
            s.fading.add(s.current);
            s.current = null;
        }
    }

    /** Everything gone at once: a new world, a change of dimension. */
    public static void clearNow() {
        SOURCES.clear();
        dimension = null;
    }

    /** Drops what has faded out, and everything if the level is no longer the one the atmospheres were set in. */
    public static void tick(double now, @Nullable ResourceKey<Level> in) {
        if (dimension != null && (in == null || !dimension.equals(in))) {
            clearNow();
            return;
        }
        for (Iterator<Source> it = SOURCES.values().iterator(); it.hasNext(); ) {
            Source s = it.next();
            s.fading.removeIf(e -> e.ramp.settled(now) && e.ramp.value(now) <= 0);
            if (s.current == null && s.fading.isEmpty()) it.remove();
        }
    }

    public static boolean any() {
        return !SOURCES.isEmpty();
    }

    /** Every profile showing at {@code now}, with its strength, for {@link AtmosphereMix}. Missing profiles are left out. */
    public static List<AtmosphereMix.Layer> layers(double now) {
        List<AtmosphereMix.Layer> out = new ArrayList<>();
        for (Source s : SOURCES.values()) {
            if (s.current != null) add(out, s.current, now);
            for (Entry e : s.fading) add(out, e, now);
        }
        return out;
    }

    private static void add(List<AtmosphereMix.Layer> out, Entry e, double now) {
        float v = e.ramp.value(now);
        if (v <= 0) return;
        AtmosphereProfile p = AtmosphereProfiles.get(e.profile);
        if (p != null) out.add(new AtmosphereMix.Layer(e.profile, p, e.options, v, e.priority));
    }
}
