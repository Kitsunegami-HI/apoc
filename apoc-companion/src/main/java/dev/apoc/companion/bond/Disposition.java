package dev.apoc.companion.bond;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.companion.face.Face;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** Optional per-character data. Other characters stay silent until a pack supplies their own words. */
public record Disposition(Map<String, Response> responses) {
    public record Response(int affection, int trust, int mood, Face face, int watchTicks, float glance) {
        public Response(int affection, int trust, int mood, Face face) {
            this(affection, trust, mood, face, 80, 0);
        }

        private static final Codec<Face> FACE = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(Face.valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                return DataResult.error(() -> "Unknown expression " + s);
            }
        }, f -> f.name().toLowerCase(Locale.ROOT));

        public static final Codec<Response> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(-20, 20).fieldOf("affection").forGetter(Response::affection),
                Codec.intRange(-20, 20).fieldOf("trust").forGetter(Response::trust),
                Codec.intRange(-50, 50).fieldOf("mood").forGetter(Response::mood),
                FACE.fieldOf("face").forGetter(Response::face),
                Codec.intRange(24, 80).optionalFieldOf("watch_ticks", 80).forGetter(Response::watchTicks),
                Codec.floatRange(-1, 1).optionalFieldOf("glance", 0f).forGetter(Response::glance)
        ).apply(i, Response::new));
    }

    public static final Codec<Disposition> CODEC = Codec.unboundedMap(Codec.STRING, Response.CODEC)
            .xmap(Disposition::new, Disposition::responses).validate(d -> {
                int known = 0;
                for (var event : Bond.Event.values()) {
                    if (d.responses.containsKey(event.key())) known++;
                    else if (event != Bond.Event.BREACH && event != Bond.Event.JOINT_RESCUE && event != Bond.Event.SHARED_FIND
                            && event != Bond.Event.RECOVERY && event != Bond.Event.MUSIC) return DataResult.error(() -> "Missing " + event.key());
                }
                if (known != d.responses.size()) return DataResult.error(() -> "Unknown memory event");
                return DataResult.success(d);
            });
    public static final CodecJsonLoader<Disposition> LOADER = new CodecJsonLoader<>("apoc_companion/bonds", CODEC) {};

    public Response to(Bond.Event event) { return responses.get(event.key()); }

    public static String words(ResourceLocation who, String line) {
        return who.getNamespace() + ".bond." + who.getPath() + "." + line;
    }
}
