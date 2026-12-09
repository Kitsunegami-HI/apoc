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
 *     sources (with the same options) counts once, its strengths added up to at most 1.</li>
 *     <li><b>Grade, wind and the like</b>: each value's offset from neutral (no grade, no wind) is added up by weight;
 *     where the weights add up past 1 it is divided by their sum, so two at full give their average rather than twice
 *     the change. Only sources that have the layer count.</li>
 *     <li><b>Haze</b>: densities add up by weight (two hazes together are thicker), down to a visibility of
 *     {@link #MIN_VISIBILITY} blocks; its colour and shape are averaged by how much density each brings.</li>
 *     <li><b>Particles</b>: every layer draws, its count times its weight; the client keeps the total within budget
 *     ({@link #share}).</li>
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
     * @param strength drawn this frame, 0–1
     */
    public record Layer(Object key, AtmosphereProfile profile, AtmosphereOptions options, float strength, int priority) {}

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
        public final float[] hazeColor = new float[3];
        public float density, base, falloff, sky, indoor, indoorDensity = 1, hazeGust;
        public float directional;
        public final float[] directionalColor = new float[3];
        /** Where the directional haze lies: a point ({@code towardX}, {@code towardZ}) or a bearing. */
        public boolean toward;
        public double towardX, towardZ;
        public float bearing;

        /** Blocks a second along x and z. */
        public float windX, windZ, gust, gustPeriod = 100, shake;

        public final List<ParticleLayer> particles = new ArrayList<>();
        public final Map<AtmosphereProfile.LensKind, LensTarget> lens = new EnumMap<>(AtmosphereProfile.LensKind.class);

        /** Chance of a flash per tick, how bright at the peak, its colour. */
        public float flashRate, flashBrightness;
        public final float[] flashColor = {1, 1, 1};

        public float night = 1;

        public boolean any() {
            return total > 0;
        }
    }

    /** Mixes {@code layers}; {@code seaLevel} stands in for a haze's base where the profile says "sea_level". */
    public static Mixed mix(List<Layer> layers, int seaLevel) {
        Mixed m = new Mixed();
        List<Layer> merged = merge(layers);
        if (merged.isEmpty()) return m;
        float[] w = weights(merged);
        int n = merged.size();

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
        float bestDirectional = 0;
        for (int i = 0; i < n; i++) {
            AtmosphereProfile.Haze h = merged.get(i).profile().haze().orElse(null);
            if (h == null || w[i] <= 0) continue;
            float d = w[i] * h.density();
            m.density += d;
            densityWeight += d;
            addColor(color, h.color(), d);
            m.base += d * h.base().orElse(seaLevel);
            m.falloff += d * h.falloff();
            m.sky += d * h.sky();
            m.indoor += d * h.indoor();
            indoorDensity += d * h.indoorDensity();
            m.hazeGust += d * h.gust();
            AtmosphereOptions o = merged.get(i).options();
            boolean pointed = o.towardX().isPresent() || o.hazeBearing().isPresent();
            float directional = w[i] * h.directional();
            if (pointed && directional > bestDirectional) {
                bestDirectional = directional;
                m.directional = directional;
                int dc = h.directionalColor().orElse(darker(h.color()));
                unpack(dc, m.directionalColor);
                m.toward = o.towardX().isPresent();
                m.towardX = o.towardX().orElse(0d);
                m.towardZ = o.towardZ().orElse(0d);
                m.bearing = o.hazeBearing().orElse(0f);
            }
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

        // Wind: a profile's own, or the one the call gives, or both.
        float windSum = 0;
        for (int i = 0; i < n; i++) if (hasWind(merged.get(i))) windSum += w[i];
        if (windSum > 0) {
            float norm = Math.max(1, windSum);
            float periodWeight = 0, period = 0;
            for (int i = 0; i < n; i++) {
                Layer l = merged.get(i);
                if (!hasWind(l) || w[i] <= 0) continue;
                AtmosphereProfile.Wind pw = l.profile().wind().orElse(null);
                float direction = l.options().windDirection().orElse(pw == null ? 0 : pw.direction());
                float speed = l.options().windSpeed().orElse(pw == null ? 0 : pw.speed());
                float k = w[i] / norm;
                double yaw = Math.toRadians(direction);
                m.windX += (float) (-Math.sin(yaw) * speed * k);
                m.windZ += (float) (Math.cos(yaw) * speed * k);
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
        float nightWeight = 0, night = 0;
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
            if (l.profile().haze().isPresent() || !l.profile().particles().isEmpty()) {
                night += w[i] * l.profile().night();
                nightWeight += w[i];
            }
        }
        if (flashWeight > 0) {
            m.flashBrightness = Math.min(FlashSchedule.MAX_BRIGHTNESS, m.flashBrightness / Math.max(1, flashWeight));
            for (int c = 0; c < 3; c++) m.flashColor[c] = flashColor[c] / flashWeight;
        }
        if (nightWeight > 0) m.night = night / nightWeight;
        return m;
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

    /** Layers of the same profile and options count once: their strengths added (at most 1), the highest priority. */
    static List<Layer> merge(List<Layer> layers) {
        List<Layer> out = new ArrayList<>(layers.size());
        for (Layer l : layers) {
            if (l.strength() <= 0) continue;
            int found = -1;
            for (int i = 0; i < out.size(); i++) {
                Layer o = out.get(i);
                if (Objects.equals(o.key(), l.key()) && o.options().equals(l.options())) {
                    found = i;
                    break;
                }
            }
            if (found < 0) {
                out.add(new Layer(l.key(), l.profile(), l.options(), Math.min(1, l.strength()), l.priority()));
            } else {
                Layer o = out.get(found);
                out.set(found, new Layer(o.key(), o.profile(), o.options(), Math.min(1, o.strength() + l.strength()), Math.max(o.priority(), l.priority())));
            }
        }
        return out;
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

    private static boolean hasWind(Layer l) {
        return l.profile().wind().isPresent() || l.options().windDirection().isPresent() || l.options().windSpeed().isPresent();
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

    private static void unpack(int rgb, float[] into) {
        into[0] = (rgb >> 16 & 255) / 255f;
        into[1] = (rgb >> 8 & 255) / 255f;
        into[2] = (rgb & 255) / 255f;
    }

    /** The haze colour at 60%: the default colour of the directional haze. */
    private static int darker(int rgb) {
        int r = (rgb >> 16 & 255) * 6 / 10, g = (rgb >> 8 & 255) * 6 / 10, b = (rgb & 255) * 6 / 10;
        return r << 16 | g << 8 | b;
    }
}
