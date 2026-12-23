package dev.apoc.map;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/**
 * What land that nobody surveyed is taken to look like from above, where a mod or a data pack has made some biomes look
 * other than their kind does: {@code data/<namespace>/apoc_map/biome_look/<name>.json}. The ground and the leaves are
 * given as blocks, not as colours: the estimate then shows what the survey will find once somebody has been there. Of
 * two files for the same biome the first by id holds; a biome in none looks as {@link TerrainEstimate.Look} has it.
 */
@EventBusSubscriber(modid = ApocMap.MODID)
final class BiomeLooks extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LogUtils.getLogger();

    /**
     * @param biomes      ids and {@code #tags}
     * @param ground      the blocks of its ground and how much of it each is; one nobody has is left out
     * @param snowCovers  whether snow lies on it where it is cold enough for that
     * @param trees       how much of the ground is under leaves, 0-1, as seen from above
     * @param canopy      how high those are over the ground
     * @param leaves      their blocks, likewise
     */
    record Entry(List<ExtraCodecs.TagOrElementLocation> biomes, Map<ResourceLocation, Integer> ground, boolean snowCovers, float trees, int canopy, Map<ResourceLocation, Integer> leaves) {
        private static final Codec<Map<ResourceLocation, Integer>> BLOCKS = Codec.unboundedMap(ResourceLocation.CODEC, ExtraCodecs.POSITIVE_INT);
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.either(ExtraCodecs.TAG_OR_ELEMENT_ID, ExtraCodecs.TAG_OR_ELEMENT_ID.listOf()).xmap(e -> e.map(List::of, l -> l), l -> l.size() == 1 ? Either.<ExtraCodecs.TagOrElementLocation, List<ExtraCodecs.TagOrElementLocation>>left(l.getFirst()) : Either.<ExtraCodecs.TagOrElementLocation, List<ExtraCodecs.TagOrElementLocation>>right(l))
                        .fieldOf("biomes").forGetter(Entry::biomes),
                BLOCKS.fieldOf("ground").forGetter(Entry::ground),
                Codec.BOOL.optionalFieldOf("snow", true).forGetter(Entry::snowCovers),
                Codec.floatRange(0, 1).optionalFieldOf("trees", 0f).forGetter(Entry::trees),
                Codec.intRange(0, 64).optionalFieldOf("canopy", 6).forGetter(Entry::canopy),
                BLOCKS.optionalFieldOf("leaves", Map.of()).forGetter(Entry::leaves)
        ).apply(i, Entry::new));

        boolean matches(Holder<Biome> biome) {
            return biomes.stream().anyMatch(b -> b.tag() ? biome.is(TagKey.create(Registries.BIOME, b.id())) : biome.is(b.id()));
        }

        TerrainEstimate.Look look() {
            TerrainEstimate.Mix ground = mix(this.ground), leaves = mix(this.leaves);
            if (ground == null) ground = TerrainEstimate.Mix.of(MapColor.GRASS);
            return new TerrainEstimate.Look(ground, snowCovers, 0, leaves == null ? 0 : trees, canopy, leaves == null ? ground : leaves);
        }

        /** The map colours of {@code blocks}; null if nobody has any of them, or none of them has a colour. */
        @Nullable
        private static TerrainEstimate.Mix mix(Map<ResourceLocation, Integer> blocks) {
            List<MapColor> colours = new ArrayList<>();
            List<Integer> weights = new ArrayList<>();
            new TreeMap<>(blocks).forEach((id, weight) -> {
                Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
                if (block.isEmpty() || block.get().defaultMapColor() == MapColor.NONE) return;
                colours.add(block.get().defaultMapColor());
                weights.add(weight);
            });
            return colours.isEmpty() ? null : TerrainEstimate.Mix.of(colours, weights);
        }
    }

    private static volatile Map<ResourceLocation, Entry> all = Map.of();

    private BiomeLooks() {
        super(new GsonBuilder().create(), "apoc_map/biome_look");
    }

    /** What the data packs say {@code biome} looks like; null if nothing. */
    @Nullable
    static TerrainEstimate.Look of(Holder<Biome> biome) {
        for (Entry e : all.values()) if (e.matches(biome)) return e.look();
        return null;
    }

    /** Another number once other files are read, for the estimate's version. */
    static int stamp() {
        return all.hashCode();
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        Codec<Optional<Entry>> codec = ConditionalOps.createConditionalCodec(Entry.CODEC);
        ConditionalOps<JsonElement> ops = makeConditionalOps();
        Map<ResourceLocation, Entry> read = new TreeMap<>();
        files.forEach((id, json) -> {
            DataResult<Optional<Entry>> parsed = codec.parse(ops, json);
            parsed.error().ifPresent(e -> LOG.error("apoc-map: skipping {} in data/*/apoc_map/biome_look: {}", id, e.message()));
            parsed.result().flatMap(e -> e).ifPresent(e -> read.put(id, e));
        });
        use(read);
        // What was worked out by the old ones goes, and the clients' copies with it: the version is another.
        TerrainServer.forgetEstimates();
    }

    static void use(Map<ResourceLocation, Entry> looks) {
        all = Collections.unmodifiableMap(new TreeMap<>(looks));
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(new BiomeLooks());
    }
}
