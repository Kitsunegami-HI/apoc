package dev.apoc.fx.atmosphere;

import dev.apoc.fx.AtmosphereOptions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Several atmospheres at once (a disaster and the surge, say): how they come to one picture.
 * <ul>
 *     <li><b>Weights.</b> Sources of the same priority blend; a higher priority covers the lower ones by its own
 *     strength. From the highest priority down, each source's weight is its strength times the share left; the share
 *     starts at 1 and after each priority is multiplied by (1 − the largest strength in it). One profile under several
 *     sources counts once, whatever options each call gave: at one priority its strengths add up (to at most 1) before
 *     the weights are worked out; across priorities its weights add up after, so a source fading in at a higher
 *     priority covers the others by its own strength, not by the sum.</li>
 *     <li><b>Options</b> (the call's wind and where the directional haze lies): a layer may carry several, the old
 *     ones easing out as a new one eases in ({@link Weighted}); each gives a wind and a pull of the directional haze,
 *     and the layer's point the way of their average by weight, as strong as their strengths' average (up to twice
 *     the average vector, so two that point opposite ways fade through nothing rather than flip). So a change of
 *     options turns the wind and swings the haze round in place, and nothing is drawn twice.</li>
 *     <li><b>Grade, wind and the like</b>: each value's offset from neutral (no grade, no wind) is added up by weight;
 *     where the weights add up past 1 it is divided by their sum, so two at full give their average rather than twice
 *     the change. Only sources that have the layer count.</li>
 *     <li><b>Haze</b>: densities add up by weight (two hazes together are thicker), down to a visibility of
 *     {@link #MIN_VISIBILITY} blocks; its colour and shape are averaged by how much density each brings. The
 *     directional haze adds up as the wind does: each layer's pull by weight, divided by the weights' sum past 1.</li>
 *     <li><b>Clouds</b>: each counts by its weight times its amount; how much of them shows adds up by weight and is
 *     divided by the weights' sum past 1. They are over the haze of the layers that have clouds, whose sky they are, and
 *     under the haze of the others: a storm's haze closes over them.</li>
 *     <li><b>Mist</b>: as the haze: densities add up by weight, the rest is averaged by how much density each brings.</li>
 *     <li><b>Hush</b> adds up by weight, at most 1.</li>
 *     <li><b>Particles</b>: every layer draws once per profile, its count times its weight; the client keeps the total
 *     within budget ({@link #share}).</li>
 *     <li><b>Lens</b>: the most of each kind; different kinds show together.</li>
 *     <li><b>Flash</b>: the rates add up by weight and all go through one {@link FlashSchedule}.</li>
 * </ul>
 */
public final class AtmosphereMix {
    /** No mix of hazes is thicker than this visibility. */
    public static final float MIN_VISIBILITY = 8;
    /** The most particles drawn at once, all layers together, with vanilla's particle setting on "all". */
    public static final int PARTICLE_BUDGET = 16000;

    private AtmosphereMix() {}

    /**
     * One source's atmosphere as drawn now.
     *
     * @param key      what makes two layers the same atmosphere (the profile's id)
     * @param options  the call's options, more than one while a change eases in; their weights need not add up to 1
     * @param strength drawn this frame, 0–1
     */
    public record Layer(Object key, AtmosphereProfile profile, List<Weighted> options, float strength, int priority) {
        public Layer {
            options = List.copyOf(options);
            if (options.isEmpty()) throw new IllegalArgumentException("a layer needs options, if only NONE");
        }

        /** With one set of options. */
        public Layer(Object key, AtmosphereProfile profile, AtmosphereOptions options, float strength, int priority) {
            this(key, profile, List.of(new Weighted(options, 1)), strength, priority);
        }
    }

    /** One set of a layer's options and how much of it shows. */
    public record Weighted(AtmosphereOptions options, float weight) {}

    /** One layer of particles to draw, with how many. */
    public record ParticleLayer(Object key, int index, AtmosphereProfile.Particles particles, float count) {}

    /** The target of one kind of lens surface, before it builds up or clears. */
    public record LensTarget(float amount, int color, int build, int clear, float facing) {}

    /** What the layers come to. Plain fields, read by the renderer. */
    public static final class Mixed {
        public float total;

        public boolean grade;
        public final float[] tint = {1, 1, 1}, wash = {0.5f, 0.5f, 0.5f};
        public float washAmount, saturation = 1, contrast = 1, exposure, lift, vignette;

        public boolean haze;
        /** How much of the layers that have a haze shows, 0 to 1. */
        public float hazeShown;
        public final float[] hazeColor = new float[3];
        public float density, base, falloff, sky, indoor, indoorDensity = 1, hazeGust;
        public float directional;
        public final float[] directionalColor = new float[3];
        /** Which way the directional haze lies from the camera: a unit vector along x and z. */
        public float bearingX, bearingZ;

        public boolean clouds;
        public final float[] cloudDark = new float[3], cloudLight = new float[3];
        public float cloudCover, cloudAmount, cloudDrift, cloudShade;
        /** What is left of the light on the clouds at night: red, green, blue. */
        public final float[] cloudNight = new float[3];
        /** The share of the haze's density that lies over the clouds, and the most of the sky that part covers. */
        public float hazeOver, skyOver;

        public boolean mist;
        public final float[] mistColor = new float[3];
        public float mistDensity, mistHeight, mistPatch, mistCover, mistDrift, mistFar, mistDay, mistNight;
        /** How much of the mist fills low ground: always, and at dawn and in rain. */
        public float poolAlways, poolDawn;

        /** Blocks a second along x and z. */
        public float windX, windZ, gust, gustPeriod = 100, shake;
        public float hush;

        public final List<ParticleLayer> particles = new ArrayList<>();
        public final Map<AtmosphereProfile.LensKind, LensTarget> lens = new EnumMap<>(AtmosphereProfile.LensKind.class);

        /** Chance of a flash per tick, how bright at the peak, its colour. */
        public float flashRate, flashBrightness;
        public final float[] flashColor = {1, 1, 1};

        /** What is left of the light on the rest at night: red, green, blue. */
        public final float[] night = {1, 1, 1};

        public boolean any() {
            return total > 0;
        }
    }

    /** As {@link #mix(List, int, double, double)} with the camera at x = z = 0. */
    public static Mixed mix(List<Layer> layers, int seaLevel) {
        return mix(layers, seaLevel, 0, 0);
    }

    /**
     * Mixes {@code layers}; {@code seaLevel} stands in for a haze's base where the profile says "sea_level", and the
     * camera's {@code eyeX}, {@code eyeZ} give the bearing of a point the directional haze lies towards.
     */
    public static Mixed mix(List<Layer> layers, int seaLevel, double eyeX, double eyeZ) {
        Mixed m = new Mixed();
        List<Layer> grouped = merge(layers);
        if (grouped.isEmpty()) return m;
        List<Layer> merged = new ArrayList<>(grouped.size());
        List<Float> weights = new ArrayList<>(grouped.size());
        combine(grouped, weights(grouped), merged, weights);
        int n = merged.size();
        float[] w = new float[n];
        for (int i = 0; i < n; i++) w[i] = weights.get(i);
        float[][] aims = new float[n][];
        for (int i = 0; i < n; i++) aims[i] = aim(merged.get(i), eyeX, eyeZ);

        float sum = 0;
        for (float x : w) sum += x;
        m.total = sum;
        if (sum <= 0) return m;

        // Grade.
        float gradeSum = 0;
        for (int i = 0; i < n; i++) if (merged.get(i).profile().grade().isPresent()) gradeSum += w[i];
        if (gradeSum > 0) {
            m.grade = true;
            float norm = Math.max(1, gradeSum);
            AtmosphereProfile.Grade neutral = AtmosphereProfile.Grade.NEUTRAL;
            float washWeight = 0;
            float[] washColor = new float[3];
            for (int i = 0; i < n; i++) {
                AtmosphereProfile.Grade g = merged.get(i).profile().grade().orElse(null);
                if (g == null || w[i] <= 0) continue;
                float k = w[i] / norm;
                addColorOffset(m.tint, g.tint(), k);
                m.saturation += (g.saturation() - neutral.saturation()) * k;
                m.contrast += (g.contrast() - neutral.contrast()) * k;
                m.exposure += g.exposure() * k;
                m.lift += g.lift() * k;
                m.vignette += g.vignette() * k;
                m.washAmount += g.washAmount() * k;
                float ww = w[i] * g.washAmount();
                washWeight += ww;
                addColor(washColor, g.wash(), ww);
            }
            if (washWeight > 0) for (int c = 0; c < 3; c++) m.wash[c] = washColor[c] / washWeight;
        }

        // Haze.
        float densityWeight = 0, indoorDensity = 0;
        float[] color = new float[3];
        float pullX = 0, pullZ = 0, pullSum = 0, pullColorWeight = 0;
        float[] pullColor = new float[3];
        for (int i = 0; i < n; i++) {
            AtmosphereProfile.Haze h = merged.get(i).profile().haze().orElse(null);
            if (h == null || w[i] <= 0) continue;
            float d = w[i] * h.density();
            m.hazeShown = Math.min(1, m.hazeShown + w[i]);
            m.density += d;
            densityWeight += d;
            addColor(color, h.color(), d);
            m.base += d * h.base().orElse(seaLevel);
            m.falloff += d * h.falloff();
            m.sky += d * h.sky();
            m.indoor += d * h.indoor();
            indoorDensity += d * h.indoorDensity();
            m.hazeGust += d * h.gust();
            float ax = aims[i][AIM_X], az = aims[i][AIM_Z], reach = (float) Math.hypot(ax, az);
            if (h.directional() > 0 && reach > 0) {
                float a = w[i] * h.directional();
                pullX += ax * a;
                pullZ += az * a;
                pullSum += w[i] * aims[i][AIM_SHARE];
                pullColorWeight += a * reach;
                addColor(pullColor, h.directionalColor().orElse(darker(h.color())), a * reach);
            }
        }
        float pull = (float) Math.hypot(pullX, pullZ);
        if (pull > 0) {
            m.directional = pull / Math.max(1, pullSum);
            m.bearingX = pullX / pull;
            m.bearingZ = pullZ / pull;
            for (int c = 0; c < 3; c++) m.directionalColor[c] = pullColor[c] / pullColorWeight;
        }
        if (densityWeight > 0) {
            m.haze = true;
            for (int c = 0; c < 3; c++) m.hazeColor[c] = color[c] / densityWeight;
            m.base /= densityWeight;
            m.falloff /= densityWeight;
            m.sky /= densityWeight;
            m.indoor /= densityWeight;
            m.indoorDensity = indoorDensity / densityWeight;
            m.hazeGust /= densityWeight;
            m.density = Math.min(m.density, HazeMath.densityFor(MIN_VISIBILITY));
        }

        clouds(m, merged, w, densityWeight);
        mist(m, merged, w);

        // Wind: a profile's own, or the one the call gives, or both.
        float windSum = 0;
        for (int i = 0; i < n; i++) windSum += w[i] * aims[i][WIND_SHARE];
        if (windSum > 0) {
            float norm = Math.max(1, windSum);
            float periodWeight = 0, period = 0;
            for (int i = 0; i < n; i++) {
                Layer l = merged.get(i);
                if (aims[i][WIND_SHARE] <= 0 || w[i] <= 0) continue;
                AtmosphereProfile.Wind pw = l.profile().wind().orElse(null);
                float k = w[i] / norm;
                m.windX += aims[i][WIND_X] * k;
                m.windZ += aims[i][WIND_Z] * k;
                if (pw != null) {
                    m.gust += pw.gust() * k;
                    m.shake += pw.shake() * k;
                    period += pw.gustPeriod() * w[i];
                    periodWeight += w[i];
                }
            }
            if (periodWeight > 0) m.gustPeriod = period / periodWeight;
        }

        // Particles, lens, flash, night.
        float flashWeight = 0;
        float[] flashColor = new float[3];
        float nightWeight = 0;
        float[] night = new float[3];
        for (int i = 0; i < n; i++) {
            Layer l = merged.get(i);
            if (w[i] <= 0) continue;
            List<AtmosphereProfile.Particles> ps = l.profile().particles();
            for (int j = 0; j < ps.size(); j++) {
                float count = ps.get(j).count() * w[i];
                if (count > 0) m.particles.add(new ParticleLayer(l.key(), j, ps.get(j), count));
            }
            for (AtmosphereProfile.Lens lens : l.profile().lens()) {
                float amount = lens.amount() * w[i];
                LensTarget had = m.lens.get(lens.kind());
                if (had == null || amount > had.amount()) {
                    m.lens.put(lens.kind(), new LensTarget(amount, lens.color(), lens.build(), lens.clear(), lens.facing()));
                }
            }
            AtmosphereProfile.Flash f = l.profile().flash().orElse(null);
            if (f != null) {
                m.flashRate += w[i] * f.perMinute() / 1200f;
                float fw = w[i] * f.brightness();
                flashWeight += w[i];
                m.flashBrightness += fw;
                addColor(flashColor, f.color(), w[i]);
            }
            m.hush = Math.min(1, m.hush + w[i] * l.profile().hush());
            if (l.profile().haze().isPresent() || !l.profile().particles().isEmpty() || l.profile().clouds().isPresent() || l.profile().mist().isPresent()) {
                addNight(night, l.profile().night(), w[i]);
                nightWeight += w[i];
            }
        }
        if (flashWeight > 0) {
            m.flashBrightness = Math.min(FlashSchedule.MAX_BRIGHTNESS, m.flashBrightness / Math.max(1, flashWeight));
            for (int c = 0; c < 3; c++) m.flashColor[c] = flashColor[c] / flashWeight;
        }
        if (nightWeight > 0) for (int c = 0; c < 3; c++) m.night[c] = night[c] / nightWeight;
        return m;
    }

    private static void clouds(Mixed m, List<Layer> layers, float[] w, float hazeDensity) {
        float shown = 0, sum = 0, over = 0;
        for (int i = 0; i < w.length; i++) {
            AtmosphereProfile p = layers.get(i).profile();
            if (w[i] <= 0) continue;
            if (p.clouds().isEmpty()) {
                if (p.haze().isEmpty()) continue;
                float d = w[i] * p.haze().get().density();
                over += d;
                m.skyOver += d * p.haze().get().sky();
                continue;
            }
            AtmosphereProfile.Clouds c = p.clouds().get();
            float k = w[i] * c.amount();
            shown += k;
            sum += w[i];
            addColor(m.cloudDark, c.dark(), k);
            addColor(m.cloudLight, c.light(), k);
            m.cloudCover += k * c.cover();
            m.cloudDrift += k * c.drift();
            m.cloudShade += w[i] * c.shade();
            addNight(m.cloudNight, c.night().orElse(p.night()), k);
        }
        if (over > 0) {
            m.skyOver /= over;
            m.hazeOver = over / hazeDensity;
        }
        if (shown <= 0) return;
        m.clouds = true;
        for (int c = 0; c < 3; c++) {
            m.cloudDark[c] /= shown;
            m.cloudLight[c] /= shown;
            m.cloudNight[c] /= shown;
        }
        m.cloudCover /= shown;
        m.cloudDrift /= shown;
        m.cloudAmount = shown / Math.max(1, sum);
        m.cloudShade /= Math.max(1, sum);
    }

    private static void mist(Mixed m, List<Layer> layers, float[] w) {
        for (int i = 0; i < w.length; i++) {
            AtmosphereProfile.Mist mist = layers.get(i).profile().mist().orElse(null);
            if (mist == null || w[i] <= 0) continue;
            float d = w[i] * mist.density();
            m.mistDensity += d;
            addColor(m.mistColor, mist.color(), d);
            m.mistHeight += d * mist.height();
            m.mistPatch += d * mist.patch();
            m.mistCover += d * mist.cover();
            m.mistDrift += d * mist.drift();
            m.mistFar += d * mist.far();
            m.mistDay += d * mist.day();
            m.mistNight += d * mist.night();
            if (mist.pool() == AtmosphereProfile.Pool.ALWAYS) m.poolAlways += w[i];
            if (mist.pool() == AtmosphereProfile.Pool.DAWN) m.poolDawn += w[i];
        }
        float d = m.mistDensity;
        if (d <= 0) return;
        m.mist = true;
        for (int c = 0; c < 3; c++) m.mistColor[c] /= d;
        m.mistHeight /= d;
        m.mistPatch /= d;
        m.mistCover /= d;
        m.mistDrift /= d;
        m.mistFar /= d;
        m.mistDay /= d;
        m.mistNight /= d;
    }

    /**
     * The weight of each layer (already merged): sources of one priority blend; a higher priority covers the ones below
     * it by its largest strength.
     */
    static float[] weights(List<Layer> layers) {
        int n = layers.size();
        float[] w = new float[n];
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, Comparator.comparingInt((Integer i) -> layers.get(i).priority()).reversed());
        float room = 1;
        int i = 0;
        while (i < n) {
            int priority = layers.get(order[i]).priority();
            float strongest = 0;
            int j = i;
            for (; j < n && layers.get(order[j]).priority() == priority; j++) {
                float s = layers.get(order[j]).strength();
                w[order[j]] = s * room;
                strongest = Math.max(strongest, s);
            }
            room *= 1 - strongest;
            i = j;
        }
        return w;
    }

    /**
     * Layers of the same profile and priority count once: their strengths added (at most 1), and their options all
     * kept, each source's weighed by its strength.
     */
    static List<Layer> merge(List<Layer> layers) {
        List<Layer> out = new ArrayList<>(layers.size());
        for (Layer l : layers) {
            if (!(l.strength() > 0)) continue;
            int found = -1;
            for (int i = 0; i < out.size(); i++) {
                if (Objects.equals(out.get(i).key(), l.key()) && out.get(i).priority() == l.priority()) {
                    found = i;
                    break;
                }
            }
            // Each source's options weigh as much as its strength.
            if (found < 0) {
                out.add(new Layer(l.key(), l.profile(), scaled(l.options(), l.strength()), Math.min(1, l.strength()), l.priority()));
            } else {
                Layer o = out.get(found);
                List<Weighted> options = new ArrayList<>(o.options());
                options.addAll(scaled(l.options(), l.strength()));
                out.set(found, new Layer(o.key(), o.profile(), options, Math.min(1, o.strength() + l.strength()), o.priority()));
            }
        }
        return out;
    }

    /**
     * The same profile at several priorities counts once too, once each has its weight: the weights add up (at most 1)
     * and the options are kept, weighed by them. Into {@code out} and {@code outWeights}.
     */
    static void combine(List<Layer> layers, float[] w, List<Layer> out, List<Float> outWeights) {
        for (int i = 0; i < layers.size(); i++) {
            Layer l = layers.get(i);
            int found = -1;
            for (int j = 0; j < out.size(); j++) {
                if (Objects.equals(out.get(j).key(), l.key())) {
                    found = j;
                    break;
                }
            }
            if (found < 0) {
                out.add(new Layer(l.key(), l.profile(), scaled(l.options(), w[i]), l.strength(), l.priority()));
                outWeights.add(w[i]);
            } else {
                Layer o = out.get(found);
                List<Weighted> options = new ArrayList<>(o.options());
                options.addAll(scaled(l.options(), w[i]));
                out.set(found, new Layer(o.key(), o.profile(), options, o.strength(), Math.max(o.priority(), l.priority())));
                outWeights.set(found, Math.min(1, outWeights.get(found) + w[i]));
            }
        }
    }

    /** {@code options} with weights adding up to {@code total}. */
    private static List<Weighted> scaled(List<Weighted> options, float total) {
        float sum = 0;
        for (Weighted o : options) sum += Math.max(0, o.weight());
        List<Weighted> out = new ArrayList<>(options.size());
        for (Weighted o : options) out.add(new Weighted(o.options(), sum > 0 ? Math.max(0, o.weight()) / sum * total : total / options.size()));
        return out;
    }

    private static final int WIND_X = 0, WIND_Z = 1, AIM_X = 2, AIM_Z = 3, WIND_SHARE = 4, AIM_SHARE = 5;

    /**
     * A layer's wind (blocks a second along x and z) and the pull of its directional haze (towards where it lies, as
     * long as 1 when it points somewhere): its options' average by weight, see the class notes. Also how much of the
     * options' weight has a wind and points the haze, which is how much the layer counts in the mix's sums: options
     * with no wind or no point fade those in and out with their weight.
     */
    static float[] aim(Layer l, double eyeX, double eyeZ) {
        float[] out = new float[6];
        AtmosphereProfile.Wind pw = l.profile().wind().orElse(null);
        float total = 0;
        for (Weighted o : l.options()) total += Math.max(0, o.weight());
        List<Weighted> options = l.options();
        float windLength = 0, aimLength = 0;
        for (int k = 0; k < options.size(); k++) {
            float share = total > 0 ? Math.max(0, options.get(k).weight()) / total : k == options.size() - 1 ? 1 : 0;
            if (share <= 0) continue;
            AtmosphereOptions o = options.get(k).options();
            if (pw != null || o.windDirection().isPresent() || o.windSpeed().isPresent()) {
                double yaw = Math.toRadians(o.windDirection().orElse(pw == null ? 0 : pw.direction()));
                float speed = o.windSpeed().orElse(pw == null ? 0 : pw.speed());
                out[WIND_X] += (float) (-Math.sin(yaw) * speed * share);
                out[WIND_Z] += (float) (Math.cos(yaw) * speed * share);
                windLength += speed * share;
                out[WIND_SHARE] += share;
            }
            double ux = 0, uz = 0;
            if (o.towardX().isPresent()) {
                double dx = o.towardX().get() - eyeX, dz = o.towardZ().orElseThrow() - eyeZ, len = Math.sqrt(dx * dx + dz * dz);
                if (len > 1e-3) {
                    ux = dx / len;
                    uz = dz / len;
                }
            } else if (o.hazeBearing().isPresent()) {
                double bearing = Math.toRadians(o.hazeBearing().get());
                ux = -Math.sin(bearing);
                uz = Math.cos(bearing);
            }
            if (ux != 0 || uz != 0) {
                out[AIM_X] += (float) (ux * share);
                out[AIM_Z] += (float) (uz * share);
                aimLength += share;
                out[AIM_SHARE] += share;
            }
        }
        stretch(out, WIND_X, WIND_Z, windLength);
        stretch(out, AIM_X, AIM_Z, aimLength);
        return out;
    }

    /**
     * The averaged vector at {@code [x], [z]} keeps its way but takes the average of the lengths that went into it, up
     * to twice its own length: turning by up to 120 degrees keeps its strength, and opposite ways fade through nothing.
     */
    private static void stretch(float[] v, int x, int z, float averageLength) {
        float length = (float) Math.hypot(v[x], v[z]);
        if (length <= 0) return;
        float k = Math.min(averageLength, 2 * length) / length;
        v[x] *= k;
        v[z] *= k;
    }

    /**
     * The seed of a particle layer's pattern, from its profile and place in it: all 32 bits used, so two layers showing
     * together almost never share a pattern.
     */
    public static int seed(Object key, int index) {
        int h = Objects.hashCode(key) * 31 + index;
        h ^= h >>> 16;
        h *= 0x7feb352d;
        h ^= h >>> 15;
        h *= 0x846ca68b;
        h ^= h >>> 16;
        return h;
    }

    /**
     * Shares a particle budget among layers that want {@code counts}: all get what they want if it fits; otherwise each
     * is cut by the same factor, rather than the first ones filling the budget.
     */
    public static float[] share(float[] counts, float budget) {
        float total = 0;
        for (float c : counts) total += c;
        float k = total <= budget || total <= 0 ? 1 : budget / total;
        float[] out = new float[counts.length];
        for (int i = 0; i < counts.length; i++) out[i] = counts[i] * k;
        return out;
    }

    /** Adds weight × (colour − white) to a colour that starts white: the offset of a tint from no tint. */
    private static void addColorOffset(float[] into, int rgb, float weight) {
        into[0] += ((rgb >> 16 & 255) / 255f - 1) * weight;
        into[1] += ((rgb >> 8 & 255) / 255f - 1) * weight;
        into[2] += ((rgb & 255) / 255f - 1) * weight;
    }

    private static void addColor(float[] into, int rgb, float weight) {
        into[0] += (rgb >> 16 & 255) / 255f * weight;
        into[1] += (rgb >> 8 & 255) / 255f * weight;
        into[2] += (rgb & 255) / 255f * weight;
    }

    private static void addNight(float[] into, AtmosphereProfile.Night night, float weight) {
        into[0] += night.red() * weight;
        into[1] += night.green() * weight;
        into[2] += night.blue() * weight;
    }

    /** The haze colour at 60%: the default colour of the directional haze. */
    private static int darker(int rgb) {
        int r = (rgb >> 16 & 255) * 6 / 10, g = (rgb >> 8 & 255) * 6 / 10, b = (rgb & 255) * 6 / 10;
        return r << 16 | g << 8 | b;
    }
}
