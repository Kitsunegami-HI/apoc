package dev.apoc.raid.region;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * A region profile: {@code data/<namespace>/apoc_raid/region_profile/<name>.json}, read with the lib's
 * {@code CodecJsonLoader} ({@code /reload} reads them again; {@code neoforge:conditions} work). Each region gets the
 * profile whose biomes match the biome at its centre, or as much of its land as {@code biome_share} asks for, and whose
 * {@code town_share} it has; of several, the highest priority, then the first by id. A profile with none of them matches
 * any, so it serves as the fallback.
 *
 * @param regionType the region type it gives the region (a key of {@code apoc:region_type})
 * @param dimensions where it applies; empty for every dimension cut into regions
 * @param biomes     the biomes it matches, by id or {@code #tag}; empty for any
 * @param biomeShare how much of the region must be of those biomes, 0-1; at 0 the one at its centre decides
 * @param townShare  how much of the region must be town land ({@link dev.apoc.lib.service.TownQuery}), 0-1
 * @param priority   which wins when several match: the highest
 * @param tierBonus  added to the tier the region's distance from 0,0 gives, keeping it within 1-5
 * @param loot       how many times as much there is to find in it, whatever its tier
 * @param baseMiasma the miasma an empty region drifts back to (and a region nobody has been to starts at)
 * @param safeZone   the whole region is a safe zone: no spawns
 */
public record RegionProfile(ResourceLocation regionType, List<ResourceLocation> dimensions, List<ExtraCodecs.TagOrElementLocation> biomes,
                            double biomeShare, double townShare,
                            int priority, int tierBonus, double loot, float baseMiasma, boolean safeZone) {
    public static final Codec<RegionProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("region_type").forGetter(RegionProfile::regionType),
            ResourceLocation.CODEC.listOf().optionalFieldOf("dimensions", List.of()).forGetter(RegionProfile::dimensions),
            ExtraCodecs.TAG_OR_ELEMENT_ID.listOf().optionalFieldOf("biomes", List.of()).forGetter(RegionProfile::biomes),
            Codec.doubleRange(0, 1).optionalFieldOf("biome_share", 0.0).forGetter(RegionProfile::biomeShare),
            Codec.doubleRange(0, 1).optionalFieldOf("town_share", 0.0).forGetter(RegionProfile::townShare),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(RegionProfile::priority),
            Codec.intRange(-4, 4).optionalFieldOf("tier_bonus", 0).forGetter(RegionProfile::tierBonus),
            Codec.doubleRange(0, 10).optionalFieldOf("loot", 1.0).forGetter(RegionProfile::loot),
            Codec.floatRange(0, 100).optionalFieldOf("base_miasma", 0f).forGetter(RegionProfile::baseMiasma),
            Codec.BOOL.optionalFieldOf("safe_zone", false).forGetter(RegionProfile::safeZone)
    ).apply(i, RegionProfile::new));

    public RegionProfile {
        dimensions = List.copyOf(dimensions);
        biomes = List.copyOf(biomes);
    }

    public boolean appliesIn(ResourceKey<Level> dimension) {
        return dimensions.isEmpty() || dimensions.contains(dimension.location());
    }

    /** Whether {@code biome} is one of this profile's; any biome is, when it lists none. */
    public boolean matches(Holder<Biome> biome) {
        if (biomes.isEmpty()) return true;
        for (ExtraCodecs.TagOrElementLocation b : biomes) {
            if (b.tag() ? biome.is(TagKey.create(Registries.BIOME, b.id())) : biome.is(b.id())) return true;
        }
        return false;
    }

    /** The region's tier: the one its distance gives, plus this profile's bonus, within 1-5. */
    public int tier(int byDistance) {
        return Math.clamp(byDistance + tierBonus, 1, 5);
    }
}
