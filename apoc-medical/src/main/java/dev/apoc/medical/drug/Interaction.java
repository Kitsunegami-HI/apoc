package dev.apoc.medical.drug;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** A pair of different classes, or one whose side effects change in foul air. Count each rule once per dose. */
record Interaction(List<String> classes, float load, float effect, float miasma) {
    static final Codec<Interaction> CODEC = RecordCodecBuilder.<Interaction>create(i -> i.group(
            Codec.STRING.listOf().fieldOf("classes").forGetter(Interaction::classes),
            Codec.floatRange(0, Float.MAX_VALUE).optionalFieldOf("load", 1f).forGetter(Interaction::load),
            Codec.floatRange(0, Float.MAX_VALUE).optionalFieldOf("effect", 1f).forGetter(Interaction::effect),
            Codec.floatRange(0, Float.MAX_VALUE).optionalFieldOf("miasma", 1f).forGetter(Interaction::miasma)
    ).apply(i, Interaction::new)).validate(r -> r.classes.size() == 1 && r.effect == 1 && r.load == 1
            || r.classes.size() == 2 && !r.classes.getFirst().equals(r.classes.getLast()) && r.miasma == 1
            ? DataResult.success(r) : DataResult.error(() -> "Use one class for miasma or two distinct classes for load and effect"));

    static volatile List<Interaction> rules = List.of();
    static final CodecJsonLoader<Interaction> LOADER = new CodecJsonLoader<>("apoc_medical/drug_interaction", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Interaction> entries) {
            rules = List.copyOf(entries.values());
        }
    };

    boolean applies(Body body, Drug drug) {
        String first = classes.getFirst(), last = classes.getLast();
        boolean a = drug.classes().contains(first), b = drug.classes().contains(last);
        if (classes.size() == 1) return a && body.inMiasma();
        if (a == b) return false;
        for (Dose dose : body.drugs()) {
            Drug other = Drugs.get(dose.drug());
            if (other != null && other != drug && other.classes().contains(a ? last : first)
                    && !other.classes().contains(a ? first : last) && other.curve().strength(dose.age()) > 0) return true;
        }
        return false;
    }
}
