package dev.apoc.land.look;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.land.ApocLand;
import dev.apoc.land.LandConfig;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.AmbientAdditionsSettings;
import net.minecraft.world.level.biome.AmbientParticleSettings;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;

/**
 * Makes biomes of the game look like one sort of land: their weather and colours, and what is taken from them and given to
 * them as the world is made. {@code data/<namespace>/neoforge/biome_modifier/}, type {@code apoc_land:land}.
 *
 * @param climate how warm and wet it is; as it was if there is none
 * @param colours any of {@code sky fog water water_fog grass foliage}, as {@code "#rrggbb"}
 * @param air     what drifts in the air
 * @param wind    what is heard there all the time
 * @param sound   and what now and then
 * @param without the sorts of creatures that no longer live there
 * @param strip   what no longer comes there as the world is made
 * @param add     what comes instead, by step
 */
public record LandModifier(HolderSet<Biome> biomes, Optional<Climate> climate, Map<String, Integer> colours, Optional<AmbientParticleSettings> air,
                           Optional<Holder<SoundEvent>> wind, Optional<AmbientAdditionsSettings> sound,
                           List<MobCategory> without, HolderSet<PlacedFeature> strip, Map<GenerationStep.Decoration, HolderSet<PlacedFeature>> add) implements BiomeModifier {
    /**
     * Below 0.15 it snows; in degrees, apoc-medical has 30 times it less 6.
     *
     * @param modifier {@code none}: it is as warm everywhere, and the frozen seas have none of the game's warm patches; as it was if this says none
     */
    public record Climate(boolean rain, float temperature, float downfall, Optional<Biome.TemperatureModifier> modifier) {
        static final Codec<Climate> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("rain").forGetter(Climate::rain),
                Codec.FLOAT.fieldOf("temperature").forGetter(Climate::temperature),
                Codec.FLOAT.fieldOf("downfall").forGetter(Climate::downfall),
                Biome.TemperatureModifier.CODEC.optionalFieldOf("temperature_modifier").forGetter(Climate::modifier)
        ).apply(i, Climate::new));
    }

    private static final Codec<Integer> COLOUR = Codec.STRING.comapFlatMap(s -> {
        try {
            if (s.length() == 7 && s.charAt(0) == '#') return DataResult.success(Integer.parseInt(s.substring(1), 16));
        } catch (NumberFormatException e) {
            // Said below.
        }
        return DataResult.error(() -> "no colour: " + s);
    }, c -> String.format("#%06x", c));

    public static final MapCodec<LandModifier> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            RegistryCodecs.homogeneousList(Registries.BIOME).fieldOf("biomes").forGetter(LandModifier::biomes),
            Climate.CODEC.optionalFieldOf("climate").forGetter(LandModifier::climate),
            Codec.unboundedMap(Codec.STRING, COLOUR).optionalFieldOf("colours", Map.of()).forGetter(LandModifier::colours),
            AmbientParticleSettings.CODEC.optionalFieldOf("air").forGetter(LandModifier::air),
            SoundEvent.CODEC.optionalFieldOf("wind").forGetter(LandModifier::wind),
            AmbientAdditionsSettings.CODEC.optionalFieldOf("sound").forGetter(LandModifier::sound),
            MobCategory.CODEC.listOf().optionalFieldOf("without", List.of()).forGetter(LandModifier::without),
            RegistryCodecs.homogeneousList(Registries.PLACED_FEATURE).optionalFieldOf("strip", HolderSet.empty()).forGetter(LandModifier::strip),
            Codec.unboundedMap(GenerationStep.Decoration.CODEC, RegistryCodecs.homogeneousList(Registries.PLACED_FEATURE)).optionalFieldOf("add", Map.of()).forGetter(LandModifier::add)
    ).apply(i, LandModifier::new));

    @Override
    public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (!LandConfig.LAND.get() || !biomes.contains(biome)) return;
        switch (phase) {
            case ADD -> add.forEach((step, features) -> features.forEach(f -> builder.getGenerationSettings().addFeature(step, f)));
            case REMOVE -> {
                for (GenerationStep.Decoration step : GenerationStep.Decoration.values()) builder.getGenerationSettings().getFeatures(step).removeIf(strip::contains);
                without.forEach(sort -> builder.getMobSpawnSettings().getSpawner(sort).clear());
            }
            case MODIFY -> {
                climate.ifPresent(c -> {
                    builder.getClimateSettings().setHasPrecipitation(c.rain());
                    builder.getClimateSettings().setTemperature(c.temperature());
                    builder.getClimateSettings().setDownfall(c.downfall());
                    c.modifier().ifPresent(builder.getClimateSettings()::setTemperatureModifier);
                });
                colours.forEach((of, colour) -> {
                    switch (of) {
                        case "sky" -> builder.getSpecialEffects().skyColor(colour);
                        case "fog" -> builder.getSpecialEffects().fogColor(colour);
                        case "water" -> builder.getSpecialEffects().waterColor(colour);
                        case "water_fog" -> builder.getSpecialEffects().waterFogColor(colour);
                        case "grass" -> builder.getSpecialEffects().grassColorOverride(colour).grassColorModifier(net.minecraft.world.level.biome.BiomeSpecialEffects.GrassColorModifier.NONE);
                        case "foliage" -> builder.getSpecialEffects().foliageColorOverride(colour);
                        default -> throw new IllegalArgumentException(ApocLand.MODID + ": nothing called " + of + " has a colour");
                    }
                });
                air.ifPresent(a -> builder.getSpecialEffects().ambientParticle(a));
                wind.ifPresent(w -> builder.getSpecialEffects().ambientLoopSound(w));
                sound.ifPresent(s -> builder.getSpecialEffects().ambientAdditionsSound(s));
            }
            default -> {}
        }
    }

    @Override
    public MapCodec<? extends BiomeModifier> codec() {
        return CODEC;
    }
}
