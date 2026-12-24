package dev.apoc.fx.atmosphere;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.util.StringRepresentable;
import org.slf4j.Logger;

/**
 * An atmosphere: what a kind of weather or disaster looks like, layer by layer. Read from resource packs
 * ({@code assets/<namespace>/apoc_fx/atmosphere/<path>.json}, id {@code <namespace>:<path>}); the server only says which
 * one a player has and how strongly ({@link dev.apoc.fx.Atmosphere}). Every layer may be left out, and every field has a
 * default; a value out of its range is clamped into it and logged. The fields and their ranges are in the design doc,
 * apoc-fx, "大气层".
 *
 * @param night what is left of the light on the haze, the clouds, the mist and the particles at night, as vanilla's sky darkens (night, rain, thunder)
 * @param hush  how much of the biome's own loop (its wind) goes away
 */
public record AtmosphereProfile(Optional<Grade> grade, Optional<Haze> haze, List<Particles> particles, Optional<Wind> wind, List<Lens> lens,
                                Optional<Flash> flash, Night night, Optional<Clouds> clouds, Optional<Mist> mist, float hush) {
    private static final Logger LOG = LogUtils.getLogger();

    /** {@code "#RRGGBB"}. */
    public static final Codec<Integer> COLOR = Codec.STRING.comapFlatMap(AtmosphereProfile::parseColor,
            rgb -> String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF));

    public static final AtmosphereProfile EMPTY = new AtmosphereProfile(Optional.empty(), Optional.empty(), List.of(), Optional.empty(), List.of(),
            Optional.empty(), Night.STANDARD, Optional.empty(), Optional.empty(), 0);

    public static final Codec<AtmosphereProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            Grade.CODEC.optionalFieldOf("grade").forGetter(AtmosphereProfile::grade),
            Haze.CODEC.optionalFieldOf("haze").forGetter(AtmosphereProfile::haze),
            Particles.CODEC.listOf().optionalFieldOf("particles", List.of()).forGetter(AtmosphereProfile::particles),
            Wind.CODEC.optionalFieldOf("wind").forGetter(AtmosphereProfile::wind),
            Lens.CODEC.listOf().optionalFieldOf("lens", List.of()).forGetter(AtmosphereProfile::lens),
            Flash.CODEC.optionalFieldOf("flash").forGetter(AtmosphereProfile::flash),
            Night.CODEC.optionalFieldOf("night", Night.STANDARD).forGetter(AtmosphereProfile::night),
            Clouds.CODEC.optionalFieldOf("clouds").forGetter(AtmosphereProfile::clouds),
            Mist.CODEC.optionalFieldOf("mist").forGetter(AtmosphereProfile::mist),
            ranged("hush", 0, 1).optionalFieldOf("hush", 0f).forGetter(AtmosphereProfile::hush)
    ).apply(i, AtmosphereProfile::new));

    public AtmosphereProfile {
        particles = List.copyOf(particles);
        lens = List.copyOf(lens);
    }

    /**
     * How much of the light of day there is at night: one number, or a colour, by which each of its three is multiplied. With
     * a blue one the haze is lighter than what stands before it, and one sees the wood as it stands.
     */
    public record Night(float red, float green, float blue) {
        public static final Night STANDARD = new Night(0.2f, 0.2f, 0.2f);
        public static final Codec<Night> CODEC = Codec.either(ranged("night", 0, 1), COLOR).xmap(
                e -> e.map(all -> new Night(all, all, all), rgb -> new Night((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f)),
                n -> n.red == n.green && n.green == n.blue ? Either.left(n.red) : Either.right(Math.round(n.red * 255) << 16 | Math.round(n.green * 255) << 8 | Math.round(n.blue * 255)));
    }

    /**
     * Colour grading over the whole picture. Applied in this order: {@code tint} multiplies, {@code wash} mixes towards a
     * colour, {@code saturation} and {@code contrast} (about mid-grey), {@code exposure} in stops, {@code lift} raises the
     * blacks, {@code vignette} darkens the corners.
     */
    public record Grade(int tint, int wash, float washAmount, float saturation, float contrast, float exposure, float lift, float vignette) {
        public static final Grade NEUTRAL = new Grade(0xFFFFFF, 0x808080, 0, 1, 1, 0, 0, 0);
        public static final Codec<Grade> CODEC = RecordCodecBuilder.create(i -> i.group(
                COLOR.optionalFieldOf("tint", 0xFFFFFF).forGetter(Grade::tint),
                COLOR.optionalFieldOf("wash", 0x808080).forGetter(Grade::wash),
                ranged("wash_amount", 0, 1).optionalFieldOf("wash_amount", 0f).forGetter(Grade::washAmount),
                ranged("saturation", 0, 2).optionalFieldOf("saturation", 1f).forGetter(Grade::saturation),
                ranged("contrast", 0.5f, 2).optionalFieldOf("contrast", 1f).forGetter(Grade::contrast),
                ranged("exposure", -2, 2).optionalFieldOf("exposure", 0f).forGetter(Grade::exposure),
                ranged("lift", 0, 0.5f).optionalFieldOf("lift", 0f).forGetter(Grade::lift),
                ranged("vignette", 0, 1).optionalFieldOf("vignette", 0f).forGetter(Grade::vignette)
        ).apply(i, Grade::new));
    }

    /**
     * Haze by depth: an exponential fog thickest at and below {@code base} (the dimension's sea level when empty),
     * halving every {@code falloff} blocks above it (0: the same at every height).
     *
     * @param visibility    blocks at which, at full strength and at the base height, the haze covers 95% of what is there
     * @param sky           how much of the sky the haze may cover at most
     * @param indoor        blocks in front of the camera with no haze while the camera is indoors
     * @param indoorDensity share of the density left while the camera is indoors
     * @param gust          how much of the wind's gusts shows in the density (gust 0.3 and this 0.5: ±15%)
     * @param directional   extra haze on the horizon towards a point or bearing given with the call
     *                      ({@link dev.apoc.fx.AtmosphereOptions}); nothing without one
     * @param directionalColor the colour of that extra haze; empty: the haze colour, darker
     */
    public record Haze(int color, float visibility, Optional<Integer> base, float falloff, float sky, float indoor, float indoorDensity, float gust,
                       float directional, Optional<Integer> directionalColor) {
        /** A y, or {@code "sea_level"} (written as empty). */
        private static final Codec<Optional<Integer>> BASE = Codec.either(Codec.INT, Codec.STRING).flatXmap(
                e -> e.map(y -> DataResult.success(Optional.of(y)), s -> "sea_level".equals(s) ? DataResult.success(Optional.<Integer>empty())
                        : DataResult.<Optional<Integer>>error(() -> "base is a y or \"sea_level\", not " + s)),
                o -> DataResult.success(o.<Either<Integer, String>>map(Either::left).orElseGet(() -> Either.right("sea_level"))));
        public static final Codec<Haze> CODEC = RecordCodecBuilder.create(i -> i.group(
                COLOR.optionalFieldOf("color", 0xA0A0A0).forGetter(Haze::color),
                ranged("visibility", 8, 512).optionalFieldOf("visibility", 64f).forGetter(Haze::visibility),
                BASE.optionalFieldOf("base", Optional.empty()).forGetter(Haze::base),
                ranged("falloff", 0, 1024).optionalFieldOf("falloff", 0f).forGetter(Haze::falloff),
                ranged("sky", 0, 1).optionalFieldOf("sky", 1f).forGetter(Haze::sky),
                ranged("indoor", 0, 32).optionalFieldOf("indoor", 8f).forGetter(Haze::indoor),
                ranged("indoor_density", 0, 1).optionalFieldOf("indoor_density", 1f).forGetter(Haze::indoorDensity),
                ranged("gust", 0, 1).optionalFieldOf("gust", 0f).forGetter(Haze::gust),
                ranged("directional", 0, 1).optionalFieldOf("directional", 0f).forGetter(Haze::directional),
                COLOR.optionalFieldOf("directional_color").forGetter(Haze::directionalColor)
        ).apply(i, Haze::new));

        /** The density at the base height, per block, at full strength: 95% covered at {@link #visibility}. */
        public float density() {
            return HazeMath.densityFor(visibility);
        }
    }

    /**
     * An overcast sky, on what of the picture is sky: masses of cloud with paler gaps, over the sky's own haze and under
     * that of any layer with no clouds. At the horizon there are none, only the haze. Not under a shader pack.
     *
     * @param dark   the undersides
     * @param light  the gaps, and what is thin
     * @param cover  about what share of the sky is under the dark masses
     * @param amount how much of them shows
     * @param drift  blocks a second, {@link dev.apoc.fx.client.atmosphere.AtmosphereClient#CLOUD_HEIGHT} up, the way the wind blows
     * @param night  what is left of the light on them at night; empty: as on the rest of the atmosphere
     * @param shade  how far lighter and darker the open land is by day under the gaps and the masses, in wide patches that go with them
     */
    public record Clouds(int dark, int light, float cover, float amount, float drift, Optional<Night> night, float shade) {
        public static final Codec<Clouds> CODEC = RecordCodecBuilder.create(i -> i.group(
                COLOR.optionalFieldOf("dark", 0x808080).forGetter(Clouds::dark),
                COLOR.optionalFieldOf("light", 0xC0C0C0).forGetter(Clouds::light),
                ranged("cover", 0, 1).optionalFieldOf("cover", 0.7f).forGetter(Clouds::cover),
                ranged("amount", 0, 1).optionalFieldOf("amount", 0.7f).forGetter(Clouds::amount),
                ranged("drift", 0, 40).optionalFieldOf("drift", 3f).forGetter(Clouds::drift),
                Night.CODEC.optionalFieldOf("night").forGetter(Clouds::night),
                ranged("shade", 0, 1).optionalFieldOf("shade", 0f).forGetter(Clouds::shade)
        ).apply(i, Clouds::new));
    }

    /** When mist lies in the low ground. */
    public enum Pool implements StringRepresentable {
        NEVER,
        /** From before sunrise until the sun is well up, and as long as it rains. */
        DAWN,
        ALWAYS;

        public static final Codec<Pool> CODEC = StringRepresentable.fromEnum(Pool::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Mist that lies on the ground in patches and drifts, and with {@link #pool} fills the hollows of the land up to a level
     * top. Whatever the numbers are, haze and mist together never cover more than half of what stands within
     * {@link MistMath#CLEAR} blocks: those who hunt a player do not see it at all. Not under a shader pack.
     *
     * @param density per block, at the ground, in the middle of a patch
     * @param height  blocks over the ground at which it has halved
     * @param patch   blocks from one patch to the next
     * @param cover   about what share of the ground is under it
     * @param drift   blocks a second, the way the wind blows
     * @param far     blocks from the camera at which it is gone (a pool is seen further)
     * @param day     share of the density by day
     * @param night   and by night
     */
    public record Mist(int color, float density, float height, float patch, float cover, float drift, float far, float day, float night, Pool pool) {
        public static final Codec<Mist> CODEC = RecordCodecBuilder.create(i -> i.group(
                COLOR.optionalFieldOf("color", 0xC0C8C4).forGetter(Mist::color),
                ranged("density", 0, 0.5f).optionalFieldOf("density", 0.05f).forGetter(Mist::density),
                ranged("height", 0.25f, 16).optionalFieldOf("height", 1.6f).forGetter(Mist::height),
                ranged("patch", 10, 128).optionalFieldOf("patch", 36f).forGetter(Mist::patch),
                ranged("cover", 0, 1).optionalFieldOf("cover", 0.5f).forGetter(Mist::cover),
                ranged("drift", 0, 8).optionalFieldOf("drift", 0.3f).forGetter(Mist::drift),
                ranged("far", 16, 224).optionalFieldOf("far", 96f).forGetter(Mist::far),
                ranged("day", 0, 1).optionalFieldOf("day", 1f).forGetter(Mist::day),
                ranged("night", 0, 1).optionalFieldOf("night", 1f).forGetter(Mist::night),
                Pool.CODEC.optionalFieldOf("pool", Pool.NEVER).forGetter(Mist::pool)
        ).apply(i, Mist::new));
    }

    public enum Shape implements StringRepresentable {
        /** A soft round flake that tumbles as it drifts: ash, snow. */
        FLAKE,
        /** A thin line along its velocity: rain. */
        STREAK;

        public static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Blend implements StringRepresentable {
        ALPHA,
        /** Adds light: things that glow, like embers. */
        ADD;

        public static final Codec<Blend> CODEC = StringRepresentable.fromEnum(Blend::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Particles in a box around the camera, in world coordinates: they drift with the wind, fall at {@code fall} blocks a
     * second, and, when {@code roofed}, do not fall where something is overhead.
     *
     * @param count   at full strength with vanilla's particle setting on "all"
     * @param radius  blocks around the camera, sideways; up and down it is 0.75 of that
     * @param wind    how much of the wind's speed they follow
     * @param flutter how far they sway from side to side
     * @param roofed  whether what is overhead, a tree as well, keeps them off; if not, they are under trees as in the open, but still not indoors
     * @param day     share of the count by day
     * @param night   and by night
     * @param pulse   how much each fades and comes back by itself, every 3 to 6 seconds
     * @param halo    a soft light round each, six times as wide: how bright beside its middle
     * @param above   blocks over the camera's height at which there are none any more
     */
    public record Particles(Shape shape, int color, float alpha, Blend blend, float sizeMin, float sizeMax, int count, float radius, float fall,
                            float wind, float flutter, boolean roofed, float day, float night, float pulse, float halo, float above) {
        public static final int MAX_COUNT = 8000;
        public static final Codec<Particles> CODEC = RecordCodecBuilder.create(i -> i.group(
                Shape.CODEC.optionalFieldOf("shape", Shape.FLAKE).forGetter(Particles::shape),
                COLOR.optionalFieldOf("color", 0x808080).forGetter(Particles::color),
                ranged("alpha", 0, 1).optionalFieldOf("alpha", 1f).forGetter(Particles::alpha),
                Blend.CODEC.optionalFieldOf("blend", Blend.ALPHA).forGetter(Particles::blend),
                ranged("size", 0.005f, 4).listOf(2, 2).optionalFieldOf("size", List.of(0.04f, 0.08f))
                        .forGetter(p -> List.of(p.sizeMin(), p.sizeMax())),
                Codec.INT.xmap(n -> (int) clampLogged("count", n, 0, MAX_COUNT), n -> n).optionalFieldOf("count", 1000).forGetter(Particles::count),
                ranged("radius", 4, 32).optionalFieldOf("radius", 16f).forGetter(Particles::radius),
                ranged("fall", -10, 40).optionalFieldOf("fall", 1f).forGetter(Particles::fall),
                ranged("wind", 0, 1).optionalFieldOf("wind", 1f).forGetter(Particles::wind),
                ranged("flutter", 0, 1).optionalFieldOf("flutter", 0f).forGetter(Particles::flutter),
                Codec.BOOL.optionalFieldOf("roofed", true).forGetter(Particles::roofed),
                ranged("day", 0, 1).optionalFieldOf("day", 1f).forGetter(Particles::day),
                ranged("night", 0, 1).optionalFieldOf("night", 1f).forGetter(Particles::night),
                ranged("pulse", 0, 1).optionalFieldOf("pulse", 0f).forGetter(Particles::pulse),
                ranged("halo", 0, 1).optionalFieldOf("halo", 0f).forGetter(Particles::halo),
                ranged("above", 1, 64).optionalFieldOf("above", 64f).forGetter(Particles::above)
        ).apply(i, (shape, color, alpha, blend, size, count, radius, fall, wind, flutter, roofed, day, night, pulse, halo, above) -> new Particles(shape,
                color, alpha, blend, Math.min(size.get(0), size.get(1)), Math.max(size.get(0), size.get(1)), count, radius, fall, wind, flutter, roofed,
                day, night, pulse, halo, above)));
    }

    /**
     * The wind: drives the particles, the gusts of the haze and, gently, the camera.
     *
     * @param direction  which way it blows, as a vanilla yaw: 0 towards the south (+Z), 90 towards the west (−X)
     * @param speed      blocks a second
     * @param gust       how far the speed swings either way (0.3: between 0.7 and 1.3 times), smoothly
     * @param gustPeriod ticks for one swing
     * @param shake      how much the camera sways with it (scaled by vanilla's distortion effects setting)
     */
    public record Wind(float direction, float speed, float gust, int gustPeriod, float shake) {
        public static final Codec<Wind> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.xmap(v -> Float.isFinite(v) ? v : 0f, v -> v).optionalFieldOf("direction", 0f).forGetter(Wind::direction),
                ranged("speed", 0, 30).optionalFieldOf("speed", 0f).forGetter(Wind::speed),
                ranged("gust", 0, 1).optionalFieldOf("gust", 0f).forGetter(Wind::gust),
                Codec.INT.xmap(n -> (int) clampLogged("gust_period", n, 20, 2400), n -> n).optionalFieldOf("gust_period", 100).forGetter(Wind::gustPeriod),
                ranged("shake", 0, 1).optionalFieldOf("shake", 0f).forGetter(Wind::shake)
        ).apply(i, Wind::new));
    }

    public enum LensKind implements StringRepresentable {
        DUST, FROST, WATER;

        public static final Codec<LensKind> CODEC = StringRepresentable.fromEnum(LensKind::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Something on the lens, round the edges of the picture only. It builds up over {@code build} ticks while the camera
     * is out in it and goes over {@code clear} ticks.
     *
     * @param facing how much it depends on facing into the wind: 0 not at all, 1 only when facing it
     */
    public record Lens(LensKind kind, float amount, int color, int build, int clear, float facing) {
        public static final Codec<Lens> CODEC = RecordCodecBuilder.create(i -> i.group(
                LensKind.CODEC.fieldOf("kind").forGetter(Lens::kind),
                ranged("amount", 0, 1).optionalFieldOf("amount", 0.5f).forGetter(Lens::amount),
                COLOR.optionalFieldOf("color", 0x808080).forGetter(Lens::color),
                Codec.INT.xmap(n -> (int) clampLogged("build", n, 6, 12000), n -> n).optionalFieldOf("build", 400).forGetter(Lens::build),
                Codec.INT.xmap(n -> (int) clampLogged("clear", n, 6, 12000), n -> n).optionalFieldOf("clear", 200).forGetter(Lens::clear),
                ranged("facing", 0, 1).optionalFieldOf("facing", 0f).forGetter(Lens::facing)
        ).apply(i, Lens::new));
    }

    /**
     * Flashes of light over the sky and the distance (a storm's lightning), at random, {@code perMinute} on average.
     * Never faster than the photosensitivity rules allow ({@link FlashSchedule}).
     *
     * @param brightness how much the picture is lifted at the peak, at most 0.6
     */
    public record Flash(float perMinute, float brightness, int color) {
        public static final Codec<Flash> CODEC = RecordCodecBuilder.create(i -> i.group(
                ranged("per_minute", 0, 30).optionalFieldOf("per_minute", 2f).forGetter(Flash::perMinute),
                ranged("brightness", 0, FlashSchedule.MAX_BRIGHTNESS).optionalFieldOf("brightness", 0.4f).forGetter(Flash::brightness),
                COLOR.optionalFieldOf("color", 0xE8EEFF).forGetter(Flash::color)
        ).apply(i, Flash::new));
    }

    /** A float field clamped into {@code [min, max]}; a value outside is logged once per file it is read from. */
    static Codec<Float> ranged(String name, float min, float max) {
        return Codec.FLOAT.xmap(v -> clampLogged(name, v, min, max), v -> v);
    }

    private static float clampLogged(String name, float v, float min, float max) {
        if (v >= min && v <= max) return v;
        float c = Float.isNaN(v) ? min : Math.clamp(v, min, max);
        LOG.warn("atmosphere profile: {} {} is outside {}–{}, using {}", name, v, min, max, c);
        return c;
    }

    private static DataResult<Integer> parseColor(String s) {
        if (s.length() == 7 && s.charAt(0) == '#') {
            try {
                return DataResult.success(Integer.parseInt(s.substring(1), 16));
            } catch (NumberFormatException ignored) {
                // falls through to the error
            }
        }
        return DataResult.error(() -> "a colour is \"#RRGGBB\", not " + s);
    }
}
