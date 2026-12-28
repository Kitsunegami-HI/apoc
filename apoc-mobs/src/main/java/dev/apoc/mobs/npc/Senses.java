package dev.apoc.mobs.npc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * How someone sees and hears (design doc, mobs: the first block of the creature AI): {@code
 * data/<namespace>/apoc_mobs/senses/<path>.json}. Seeing someone, they come to notice them over the notice time; that it
 * takes longer or shorter, and how far they see, goes by what the one seen is doing and where ({@link Modifiers}).
 *
 * @param sight     how far off, in blocks, they see someone standing in daylight
 * @param fov       how wide they see, in degrees, side to side; behind them they see nothing
 * @param notice    seconds it takes to notice someone right before them, and how many more for each block further off
 * @param hearing   how far they hear a noise, as a share of how far it carries
 * @param memory    seconds they look for someone they have lost sight of, where they last saw them, before giving up
 * @param modifiers what the one seen is doing and where
 */
public record Senses(float sight, float fov, Notice notice, float hearing, float memory, Modifiers modifiers) {
    private static final MapCodec<Senses> FIELDS = RecordCodecBuilder.mapCodec(i -> i.group(
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("sight", 48F).forGetter(Senses::sight),
            Codec.floatRange(1, 360).optionalFieldOf("fov", 120F).forGetter(Senses::fov),
            Notice.CODEC.optionalFieldOf("notice", Notice.DEFAULT).forGetter(Senses::notice),
            Codec.floatRange(0, 10).optionalFieldOf("hearing", 1F).forGetter(Senses::hearing),
            Codec.floatRange(0, 3600).optionalFieldOf("memory", 10F).forGetter(Senses::memory),
            Modifiers.CODEC.optionalFieldOf("modifiers", Modifiers.DEFAULT).forGetter(Senses::modifiers)
    ).apply(i, Senses::new));
    public static final Codec<Senses> CODEC = FIELDS.codec();
    private static final Logger LOG = LogUtils.getLogger();

    public static final CodecJsonLoader<Senses> LOADER = new CodecJsonLoader<>("apoc_mobs/senses", CODEC) {
        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
            files.forEach((id, file) -> {
                List<String> unknown = unknown(file);
                if (!unknown.isEmpty()) LOG.warn("{} in data/*/apoc_mobs/senses has fields nothing reads, and goes by the defaults for what they were to say: {}", id, unknown);
            });
            super.apply(files, resources, profiler);
        }
    };
    /** What one has whose senses are not in the data: a thug's. */
    public static final Senses DEFAULT = new Senses(48, 120, Notice.DEFAULT, 1, 10, Modifiers.DEFAULT);

    public static Senses of(ResourceLocation id) {
        return LOADER.get(id).orElse(DEFAULT);
    }

    /**
     * The fields of {@code file} that are none of these senses': every field is optional, so one misspelt would leave the
     * default standing without a word. Fields with a namespace ({@code neoforge:conditions}) are the loader's.
     */
    static List<String> unknown(JsonElement file) {
        List<String> out = new ArrayList<>();
        if (!(file instanceof JsonObject senses)) return out;
        unknown(senses, FIELDS, "", out);
        if (senses.get("modifiers") instanceof JsonObject modifiers) unknown(modifiers, Modifiers.FIELDS, "modifiers.", out);
        return out;
    }

    private static void unknown(JsonObject object, MapCodec<?> fields, String in, List<String> out) {
        Set<String> known = fields.keys(JsonOps.INSTANCE).map(JsonElement::getAsString).collect(Collectors.toSet());
        for (String key : object.keySet()) if (!known.contains(key) && key.indexOf(':') < 0) out.add(in + key);
    }

    /** Seconds to notice someone {@code distance} blocks off, before what they are doing. */
    public double noticeSeconds(double distance) {
        return notice.near() + notice.perBlock() * distance;
    }

    /** {@code [seconds near, seconds more per block]}. */
    public record Notice(float near, float perBlock) {
        static final Notice DEFAULT = new Notice(0.6F, 0.02F);
        static final Codec<Notice> CODEC = Codec.floatRange(0, 600).listOf(2, 2).xmap(l -> new Notice(l.get(0), l.get(1)), n -> List.of(n.near, n.perBlock));
    }

    /**
     * What the one seen is doing and where: each multiplies how long noticing them takes ({@code _notice}, or bare), or how
     * far off they are seen ({@code _sight}).
     *
     * @param crouching   crouching
     * @param still       not having moved for a second
     * @param sprinting   sprinting
     * @param darkSight   in the dark (less light than 5 where their eyes are)
     * @param darkNotice  in the dark
     * @param lampSight   in the dark with a lamp on (lib's {@code LampQuery}), in place of the dark's
     * @param lampNotice  in the dark with a lamp on
     * @param weatherSight rained or snowed on
     * @param hazeSight   in a surge (warning to ebb), a disaster at full strength, or miasma of 60 or more
     * @param partial     only partly in sight
     * @param concealment how much what they wear to hide counts ({@link Concealment}), crouching or still
     */
    public record Modifiers(float crouching, float still, float sprinting, float darkSight, float darkNotice, float lampSight,
            float lampNotice, float weatherSight, float hazeSight, float partial, float concealment) {
        public static final Modifiers DEFAULT = new Modifiers(1.5F, 1.3F, 0.7F, 0.35F, 2, 1.5F, 0.5F, 0.7F, 0.5F, 1.5F, 1);
        private static final Codec<Float> SHARE = Codec.floatRange(0, 100);
        static final MapCodec<Modifiers> FIELDS = RecordCodecBuilder.mapCodec(i -> i.group(
                SHARE.optionalFieldOf("crouching", DEFAULT.crouching).forGetter(Modifiers::crouching),
                SHARE.optionalFieldOf("still", DEFAULT.still).forGetter(Modifiers::still),
                SHARE.optionalFieldOf("sprinting", DEFAULT.sprinting).forGetter(Modifiers::sprinting),
                SHARE.optionalFieldOf("dark_sight", DEFAULT.darkSight).forGetter(Modifiers::darkSight),
                SHARE.optionalFieldOf("dark_notice", DEFAULT.darkNotice).forGetter(Modifiers::darkNotice),
                SHARE.optionalFieldOf("lamp_sight", DEFAULT.lampSight).forGetter(Modifiers::lampSight),
                SHARE.optionalFieldOf("lamp_notice", DEFAULT.lampNotice).forGetter(Modifiers::lampNotice),
                SHARE.optionalFieldOf("weather_sight", DEFAULT.weatherSight).forGetter(Modifiers::weatherSight),
                SHARE.optionalFieldOf("haze_sight", DEFAULT.hazeSight).forGetter(Modifiers::hazeSight),
                SHARE.optionalFieldOf("partial", DEFAULT.partial).forGetter(Modifiers::partial),
                SHARE.optionalFieldOf("concealment", DEFAULT.concealment).forGetter(Modifiers::concealment)
        ).apply(i, Modifiers::new));
        static final Codec<Modifiers> CODEC = FIELDS.codec();
    }
}
