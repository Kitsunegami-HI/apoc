package dev.apoc.raid.extraction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * How many extraction points a region has scattered over it, by region type (decided item 28: the region's profile
 * decides): {@code data/<namespace>/apoc_raid/extraction_density/<name>.json}. A file naming the region's type wins over
 * one naming none (the fallback); without either, the config's {@code pointsPerRegion}, {@code keyShare},
 * {@code intelShare} and {@code scatterRadius} hold. Of several, the first by file id.
 *
 * @param regionTypes the region types it is for (keys of {@code apoc:region_type}); empty for any
 * @param points      points scattered over each such region, 0-32
 * @param keyShare    the share of them that want a key (default none)
 * @param intelShare  the share that want intel from the sortie (default none); the rest are open
 * @param radius      their circles' radius
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record ExtractionDensity(List<ResourceLocation> regionTypes, int points, float keyShare, float intelShare, int radius) {
    public static final Codec<ExtractionDensity> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().optionalFieldOf("region_types", List.of()).forGetter(ExtractionDensity::regionTypes),
            Codec.intRange(0, 32).fieldOf("points").forGetter(ExtractionDensity::points),
            Codec.floatRange(0, 1).optionalFieldOf("key_share", 0f).forGetter(ExtractionDensity::keyShare),
            Codec.floatRange(0, 1).optionalFieldOf("intel_share", 0f).forGetter(ExtractionDensity::intelShare),
            Codec.intRange(1, 16).optionalFieldOf("radius", 4).forGetter(ExtractionDensity::radius)
    ).apply(i, ExtractionDensity::new));

    public static final CodecJsonLoader<ExtractionDensity> LOADER = new CodecJsonLoader<>("apoc_raid/extraction_density", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, ExtractionDensity> entries) {
            sorted = entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList();
            ScatteredPoints.forget();
        }
    };

    /** The loaded densities by file id, sorted once per load. */
    private static volatile List<ExtractionDensity> sorted = List.of();

    /** The density for a region of type {@code regionType}. */
    public static ExtractionDensity forRegion(Optional<ResourceLocation> regionType) {
        ExtractionDensity fallback = null;
        for (ExtractionDensity d : sorted) {
            if (d.regionTypes().isEmpty()) {
                if (fallback == null) fallback = d;
            } else if (regionType.isPresent() && d.regionTypes().contains(regionType.get())) {
                return d;
            }
        }
        if (fallback != null) return fallback;
        return new ExtractionDensity(List.of(), RaidConfig.pointsPerRegion(), (float) RaidConfig.keyShare(), (float) RaidConfig.intelShare(),
                RaidConfig.scatterRadius());
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
