package dev.apoc.companion.character;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Outfit;
import dev.apoc.lib.service.Skills;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Who a companion is, as data ({@code data/<namespace>/apoc_companion/characters/<path>.json}, read by {@link Personas}):
 * her name, her lines, what she is good at, and a few numbers for her manner (design doc: companions, squad AI). A
 * companion knows which she is by id ({@link #SENRYOU} unless told otherwise).
 *
 * <pre>{@code
 * {
 *   "name": "apoc_companion.senryou",        // translation key of her name
 *   "lines": "apoc_companion.line.senryou",  // her lines: <lines>.<event>.<n>, said quietly <lines>.<event>.quiet.<n>
 *   "specialty": "support",                  // assault, marksman, support, medic, breacher, scout, reclaimer
 *   "bravery": 0.6,                          // 0-1: how long she keeps to cover once hit, how much she likes the flanks
 *   "chattiness": 0.6,                       // 0-1: how often she talks when nothing is going on
 *   "reaction": [0.2, 0.6],                  // seconds from an order to moving, at random between the two
 *   "recruit": "hire",                       // how she is taken on (Recruitment): hire (paid, at her stall) or ask
 *   "skills": {"apoc:rifle": [2, 12]},       // what she herself is born to, for her specialty's ([start, highest], Aptitudes)
 *   "outfits": ["field", "shop"]             // what she has to wear; left out: all there are
 * }
 * }</pre>
 *
 * @param name       translation key of her name
 * @param lines      the prefix of her lines' translation keys, without the dot
 * @param specialty  what she is good at
 * @param bravery    0 to 1
 * @param chattiness 0 to 1
 * @param reaction   seconds from an order to moving: the least and the most
 * @param recruit    how she is taken on
 * @param skills     what she is born to, where it is not her specialty's ({@link Aptitudes})
 * @param outfits    server-authorized wardrobe, including her field and recruitment clothes
 */
public record Persona(String name, String lines, Specialty specialty, float bravery, float chattiness, List<Float> reaction, Recruitment recruit,
        Map<ResourceLocation, Skills.Grade> skills, List<Outfit> outfits) {
    public static final ResourceLocation YUI = ApocCompanion.id("haibara_yui");
    public static final ResourceLocation HARU = ApocCompanion.id("makino_haru");
    public static final ResourceLocation AKARI = ApocCompanion.id("uzuki_akari");
    private static final List<Outfit> ALL = List.of(Outfit.values());
    private static final Codec<Outfit> OUTFIT = net.minecraft.util.StringRepresentable.fromEnum(Outfit::values);

    public Persona {
        outfits = List.copyOf(outfits);
    }

    public static final ResourceLocation SENRYOU = ApocCompanion.id("senryou");
    /** 千两 as her data has her: what a companion is whose character is not in the data. */
    public static final Persona DEFAULT = new Persona("apoc_companion.senryou", "apoc_companion.line.senryou", Specialty.SUPPORT, 0.6F, 0.6F, List.of(0.2F, 0.6F),
            Recruitment.HIRE, Map.of(), ALL);

    private static final Codec<Float> SHARE = Codec.floatRange(0, 1);
    public static final Codec<Persona> CODEC = RecordCodecBuilder.<Persona>create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Persona::name),
            Codec.STRING.fieldOf("lines").forGetter(Persona::lines),
            Specialty.CODEC.fieldOf("specialty").forGetter(Persona::specialty),
            SHARE.optionalFieldOf("bravery", 0.5F).forGetter(Persona::bravery),
            SHARE.optionalFieldOf("chattiness", 0.5F).forGetter(Persona::chattiness),
            Codec.floatRange(0, 5).listOf(2, 2).optionalFieldOf("reaction", List.of(0.2F, 0.6F)).forGetter(Persona::reaction),
            Recruitment.CODEC.optionalFieldOf("recruit", Recruitment.HIRE).forGetter(Persona::recruit),
            Aptitudes.CODEC.optionalFieldOf("skills", Map.of()).forGetter(Persona::skills),
            OUTFIT.listOf().optionalFieldOf("outfits", ALL).forGetter(Persona::outfits)
    ).apply(i, Persona::new)).validate(p -> !p.outfits.containsAll(List.of(Outfit.FIELD, Outfit.SHOP)) || p.outfits.stream().distinct().count() != p.outfits.size()
            ? com.mojang.serialization.DataResult.error(() -> "outfits must include field and shop without duplicates")
            : p.reaction().get(0) <= p.reaction().get(1)
            ? com.mojang.serialization.DataResult.success(p) : com.mojang.serialization.DataResult.error(() -> "reaction: the least is more than the most"));

    /** How long she takes from an order to moving this time, in ticks: at random within her {@link #reaction}. */
    public int reactionTicks(RandomSource random) {
        float least = reaction.get(0), most = reaction.get(1);
        return Math.round(20 * (least + random.nextFloat() * (most - least)));
    }

    /** Her quickest and slowest reaction, in ticks. */
    public int fastest() {
        return Math.round(20 * reaction.get(0));
    }

    public int slowest() {
        return Math.round(20 * reaction.get(1));
    }

    /** How often she talks when nothing is going on, as a factor on the waits between (the chattier, the shorter). */
    public float chatter() {
        return Mth.lerp(chattiness, 2.0F, 0.6F);
    }
}
