package dev.apoc.fx.tone;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

/**
 * What of the world outside our own blocks is toned, and how: {@code assets/<namespace>/apoc_fx/tone/<path>.json}. Textures
 * of blocks, of particles and of the weather by name (the first rule that fits decides), and the colours a biome gives.
 */
public record ToneRules(List<Sprites> sprites, Map<BiomeColor, Tone> biome) {
    public static final ToneRules NONE = new ToneRules(List.of(), Map.of());

    public static final Codec<ToneRules> CODEC = RecordCodecBuilder.create(i -> i.group(
            Sprites.CODEC.listOf().optionalFieldOf("sprites", List.of()).forGetter(ToneRules::sprites),
            Codec.unboundedMap(BiomeColor.CODEC, Tone.CODEC).optionalFieldOf("biome", Map.of()).forGetter(ToneRules::biome))
            .apply(i, ToneRules::new));

    /** The colours a biome gives. */
    public enum BiomeColor implements StringRepresentable {
        GRASS("grass"), FOLIAGE("foliage"), WATER("water"), WATER_FOG("water_fog"), SKY("sky"), FOG("fog");

        public static final Codec<BiomeColor> CODEC = StringRepresentable.fromEnum(BiomeColor::values);
        private final String name;

        BiomeColor(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** Textures of these mods whose path (as in a block model, {@code block/oak_planks}, a particle's, {@code splash_0}, or {@code environment/rain}) fits as a whole; without a tone they stay as drawn. */
    public record Sprites(List<String> namespaces, Pattern paths, Tone tone) {
        private static final Codec<Pattern> PATTERN = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(Pattern.compile(s));
            } catch (PatternSyntaxException e) {
                return DataResult.error(() -> "not a pattern: " + s + " (" + e.getDescription() + ")");
            }
        }, Pattern::pattern);

        static final Codec<Sprites> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.listOf().fieldOf("namespaces").forGetter(Sprites::namespaces),
                PATTERN.fieldOf("paths").forGetter(Sprites::paths),
                Tone.CODEC.optionalFieldOf("tone", Tone.NONE).forGetter(Sprites::tone))
                .apply(i, Sprites::new));

        boolean fits(ResourceLocation sprite) {
            return namespaces.contains(sprite.getNamespace()) && paths.matcher(sprite.getPath()).matches();
        }
    }

    /** All of {@code files} as one: their texture rules one after the other, and for a biome colour the last that names it. */
    public static ToneRules join(List<ToneRules> files) {
        List<Sprites> sprites = new ArrayList<>();
        Map<BiomeColor, Tone> biome = new EnumMap<>(BiomeColor.class);
        for (ToneRules f : files) {
            sprites.addAll(f.sprites);
            biome.putAll(f.biome);
        }
        return new ToneRules(List.copyOf(sprites), Map.copyOf(biome));
    }

    /** How to tone this texture. */
    public Tone sprite(ResourceLocation sprite) {
        for (Sprites s : sprites) {
            if (s.fits(sprite)) return s.tone;
        }
        return Tone.NONE;
    }

    public Tone biome(BiomeColor color) {
        return biome.getOrDefault(color, Tone.NONE);
    }
}
