package dev.apoc.fx.atmosphere;

import dev.apoc.fx.AtmosphereOptions;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * The atmospheres one player sees, by source: each source's current profile with its strength on the way to a target
 * ({@link Ramp}), and profiles it has moved off that are still fading out.
 * <ul>
 *     <li>A different profile cross-fades: the old one fades out as the new one fades in.</li>
 *     <li>Different options for the same profile (a new wind, the storm's eye moved) ease in place: the profile stays
 *     one layer, and its old options ease out as the new ones ease in over the same ticks
 *     ({@link AtmosphereMix.Weighted}). A layer keeps at most {@link #MAX_OPTIONS} sets of options; past that the
 *     lightest goes, and its weight passes to the set that came after it (the nearest to it), so nothing jumps.</li>
 *     <li>Strengths and options that are not finite numbers are turned away: the call changes nothing.</li>
 * </ul>
 */
public final class AtmosphereSources {
    /** The most sets of options one layer eases between at once. */
    public static final int MAX_OPTIONS = 16;

    private static final class Options {
        final AtmosphereOptions options;
        Ramp weight;

        Options(AtmosphereOptions options, Ramp weight) {
            this.options = options;
            this.weight = weight;
        }
    }

    private static final class Entry {
        final ResourceLocation profile;
        int priority;
        Ramp ramp;
        /** The newest last. */
        final List<Options> options = new ArrayList<>();

        Entry(ResourceLocation profile, int priority, Ramp ramp, AtmosphereOptions options) {
            this.profile = profile;
            this.priority = priority;
            this.ramp = ramp;
            this.options.add(new Options(options, Ramp.at(1)));
        }

        /** Eases to {@code to} over {@code ticks}: the others out, it in (from where it is, if it is still easing out). */
        void aim(AtmosphereOptions to, int ticks, double now) {
            if (options.getLast().options.equals(to)) return;
            Options back = null;
            for (Options o : options) if (o.options.equals(to)) back = o;
            for (Options o : options) o.weight = o.weight.toward(o == back ? 1 : 0, ticks, now);
            if (back != null) {
                options.remove(back);
                options.add(back);
                return;
            }
            if (options.size() >= MAX_OPTIONS) fold(now);
            options.add(new Options(to, Ramp.at(0).toward(1, ticks, now)));
        }

        /** Drops the lightest set but the newest; its weight goes to the one after it. */
        private void fold(double now) {
            int lightest = 0;
            for (int i = 1; i < options.size() - 1; i++) {
                if (options.get(i).weight.value(now) < options.get(lightest).weight.value(now)) lightest = i;
            }
            Options gone = options.remove(lightest);
            Options next = options.get(lightest);
            next.weight = next.weight.plus(gone.weight, now);
        }

        void prune(double now) {
            Options newest = options.getLast();
            options.removeIf(o -> o != newest && o.weight.settled(now) && o.weight.value(now) <= 0);
        }
    }

    private static final class Source {
        @Nullable Entry current;
        final List<Entry> fading = new ArrayList<>();
    }

    private final Map<ResourceLocation, Source> sources = new LinkedHashMap<>();

    /**
     * {@code source} puts {@code profile} on, or changes it: strength, priority, options. Returns false, changing
     * nothing, if the strength or options are not finite.
     */
    public boolean set(ResourceLocation source, ResourceLocation profile, float strength, int ticks, int priority, AtmosphereOptions options,
                       double now) {
        if (!Float.isFinite(strength) || !options.finite()) return false;
        Source s = sources.computeIfAbsent(source, k -> new Source());
        if (s.current != null && s.current.profile.equals(profile)) {
            s.current.ramp = s.current.ramp.toward(strength, ticks, now);
            s.current.priority = priority;
            s.current.aim(options, ticks, now);
            return true;
        }
        if (s.current != null) {
            s.current.ramp = s.current.ramp.toward(0, ticks, now);
            s.fading.add(s.current);
            s.current = null;
        }
        // Coming back to one that is still fading out: from where it is.
        for (Iterator<Entry> it = s.fading.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (e.profile.equals(profile)) {
                it.remove();
                e.ramp = e.ramp.toward(strength, ticks, now);
                e.priority = priority;
                e.aim(options, ticks, now);
                s.current = e;
                return true;
            }
        }
        s.current = new Entry(profile, priority, Ramp.at(0).toward(strength, ticks, now), options);
        return true;
    }

    /**
     * Moves {@code source}'s strength, and with {@code options} eases to them. Returns false, changing nothing, if the
     * strength or options are not finite; true otherwise, also when the source has nothing on.
     */
    public boolean strength(ResourceLocation source, float strength, int ticks, @Nullable AtmosphereOptions options, double now) {
        if (!Float.isFinite(strength) || options != null && !options.finite()) return false;
        Source s = sources.get(source);
        if (s == null || s.current == null) return true;
        s.current.ramp = s.current.ramp.toward(strength, ticks, now);
        if (options != null) s.current.aim(options, ticks, now);
        return true;
    }

    /** Fades out {@code source}'s atmosphere, or every source's (null). */
    public void clear(@Nullable ResourceLocation source, int ticks, double now) {
        for (Map.Entry<ResourceLocation, Source> e : sources.entrySet()) {
            if (source != null && !source.equals(e.getKey())) continue;
            Source s = e.getValue();
            if (s.current == null) continue;
            s.current.ramp = s.current.ramp.toward(0, ticks, now);
            s.fading.add(s.current);
            s.current = null;
        }
    }

    /** Everything gone at once. */
    public void clearAll() {
        sources.clear();
    }

    /** Drops what has faded out: profiles, and options eased out. */
    public void tick(double now) {
        for (Iterator<Source> it = sources.values().iterator(); it.hasNext(); ) {
            Source s = it.next();
            s.fading.removeIf(e -> e.ramp.settled(now) && e.ramp.value(now) <= 0);
            if (s.current != null) s.current.prune(now);
            for (Entry e : s.fading) e.prune(now);
            if (s.current == null && s.fading.isEmpty()) it.remove();
        }
    }

    public boolean any() {
        return !sources.isEmpty();
    }

    /**
     * Every profile showing at {@code now}, with its strength and options, for {@link AtmosphereMix}. Profiles that
     * {@code profiles} does not know are left out.
     */
    public List<AtmosphereMix.Layer> layers(double now, Function<ResourceLocation, AtmosphereProfile> profiles) {
        List<AtmosphereMix.Layer> out = new ArrayList<>();
        for (Source s : sources.values()) {
            if (s.current != null) add(out, s.current, now, profiles);
            for (Entry e : s.fading) add(out, e, now, profiles);
        }
        return out;
    }

    private static void add(List<AtmosphereMix.Layer> out, Entry e, double now, Function<ResourceLocation, AtmosphereProfile> profiles) {
        float v = e.ramp.value(now);
        if (v <= 0) return;
        AtmosphereProfile p = profiles.apply(e.profile);
        if (p == null) return;
        List<AtmosphereMix.Weighted> options = new ArrayList<>(e.options.size());
        for (Options o : e.options) {
            float w = o.weight.value(now);
            if (w > 0) options.add(new AtmosphereMix.Weighted(o.options, w));
        }
        if (options.isEmpty()) options.add(new AtmosphereMix.Weighted(e.options.getLast().options, 1));
        out.add(new AtmosphereMix.Layer(e.profile, p, options, v, e.priority));
    }
}
