package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.LockQuery;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.raid.ApocRaid;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * How much more there is to be had in some places than in others ({@link LootByValue}), from
 * {@code data/<namespace>/apoc_raid/loot_value/}; of files that say different things of the same, the last by id holds.
 *
 * @param structures by structure, an id or a {@code #tag}; one that changes place ({@link MovingStructures}) by the id of its
 *                   kind, a town's building ({@link TownQuery}) or a lone one ({@link BuildingQuery}) by its own
 * @param town       in a town, in no such structure or building
 * @param elsewhere  in any other, and in none
 * @param locks      behind a lock, by its category ({@link LockQuery}); behind several the best of them counts
 * @param radiation  where there is radiation, by how much ({@link Radiated})
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record LootValues(Map<String, Place> structures, Optional<Place> town, Optional<Place> elsewhere, Map<ResourceLocation, Double> locks, List<Radiated> radiation) {
    /**
     * A sort of place.
     *
     * @param value what there is to be had there is worth this many times as much
     * @param theme what it is ({@link LootPool})
     */
    public record Place(double value, ResourceLocation theme) {
        /** Where nothing is said of a place. */
        static final Place PLAIN = new Place(1, LootPool.MILITARY);
        private static final Codec<Double> VALUE = Codec.doubleRange(0, 1000);
        static final Codec<Place> CODEC = Codec.withAlternative(RecordCodecBuilder.create(i -> i.group(
                VALUE.fieldOf("value").forGetter(Place::value),
                ResourceLocation.CODEC.optionalFieldOf("theme", LootPool.MILITARY).forGetter(Place::theme)
        ).apply(i, Place::new)), VALUE, value -> new Place(value, LootPool.MILITARY));
    }

    /**
     * Somewhere radioactive: in more than no radiation, and {@code dose} a second or more, there is {@code value} times as
     * much to be had; of several, the one of the highest dose counts.
     */
    public record Radiated(double dose, double value) {
        static final Codec<Radiated> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.doubleRange(0, Double.MAX_VALUE).fieldOf("dose").forGetter(Radiated::dose),
                Place.VALUE.fieldOf("value").forGetter(Radiated::value)
        ).apply(i, Radiated::new));
    }

    public static final Codec<LootValues> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Place.CODEC).optionalFieldOf("structures", Map.of()).forGetter(LootValues::structures),
            Place.CODEC.optionalFieldOf("town").forGetter(LootValues::town),
            Place.CODEC.optionalFieldOf("elsewhere").forGetter(LootValues::elsewhere),
            Codec.unboundedMap(ResourceLocation.CODEC, Place.VALUE).optionalFieldOf("locks", Map.of()).forGetter(LootValues::locks),
            Radiated.CODEC.listOf().optionalFieldOf("radiation", List.of()).forGetter(LootValues::radiation)
    ).apply(i, LootValues::new));

    /** What all the files say together. */
    private static volatile LootValues all = new LootValues(Map.of(), Optional.empty(), Optional.empty(), Map.of(), List.of());

    public static final CodecJsonLoader<LootValues> LOADER = new CodecJsonLoader<>("apoc_raid/loot_value", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, LootValues> entries) {
            Map<String, Place> structures = new HashMap<>();
            Place[] town = {null}, elsewhere = {null};
            Map<ResourceLocation, Double> locks = new HashMap<>();
            Map<Double, Radiated> radiation = new HashMap<>();
            entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).forEach(file -> {
                structures.putAll(file.structures);
                file.town.ifPresent(place -> town[0] = place);
                file.elsewhere.ifPresent(place -> elsewhere[0] = place);
                locks.putAll(file.locks);
                file.radiation.forEach(r -> radiation.put(r.dose, r));
            });
            all = new LootValues(Map.copyOf(structures), Optional.ofNullable(town[0]), Optional.ofNullable(elsewhere[0]), Map.copyOf(locks), List.copyOf(radiation.values()));
        }
    };

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** What sort of place {@code pos} is: the structure it is in, the best if several, or the town, or elsewhere. */
    public static Place at(ServerLevel level, BlockPos pos) {
        return placed(level, pos).place();
    }

    /**
     * The sort of place {@code pos} is, and the structure that makes it so.
     *
     * @param structure the structure or the town's building it counts as being in; empty elsewhere, a town's other places too
     */
    public record Placed(Optional<ResourceLocation> structure, Place place) {}

    /** What sort of place {@code pos} is, and which structure makes it so: the best of those it is in, or none. */
    public static Placed placed(ServerLevel level, BlockPos pos) {
        return placed(level, pos, MovingStructures.get().at(level, pos).map(MovingStructures.Standing::kind));
    }

    /** The same with {@code moving} the one of those that change place that {@code pos} is in: no structure to the world, so by its id alone. */
    public static Placed placed(ServerLevel level, BlockPos pos, Optional<ResourceLocation> moving) {
        LootValues values = all;
        Place best = moving.map(id -> values.structures.get(id.toString())).orElse(null);
        if (best != null) return new Placed(moving, best);
        Holder<Structure> in = null;
        for (Holder<Structure> structure : structures(level, pos)) {
            Place place = values.of(structure);
            if (place != null && (best == null || place.value > best.value)) {
                best = place;
                in = structure;
            }
        }
        if (best == null) return outside(level, pos, values);
        return new Placed(in.unwrapKey().map(key -> key.location()), best);
    }

    /** What sort of place {@code pos} is where no structure makes it one: a town's building, a town, a lone building, or elsewhere. */
    private static Placed outside(ServerLevel level, BlockPos pos, LootValues values) {
        ChunkPos chunk = new ChunkPos(pos);
        TownQuery towns = TownQuery.get();
        boolean town = towns.isTown(level, chunk);
        Optional<ResourceLocation> building = (town ? towns.building(level, chunk).map(TownQuery.Building::id) : BuildingQuery.get().at(level, pos).map(BuildingQuery.Building::type))
                .filter(id -> values.structures.containsKey(id.toString()));
        return new Placed(building, building.map(id -> values.structures.get(id.toString())).orElse((town ? values.town : values.elsewhere).orElse(Place.PLAIN)));
    }

    /** The structures {@code pos} is in. */
    static List<Holder<Structure>> structures(ServerLevel level, BlockPos pos) {
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return level.structureManager().startsForStructure(new ChunkPos(pos), structure -> true).stream()
                .filter(start -> start.getPieces().stream().anyMatch(piece -> piece.getBoundingBox().isInside(pos)))
                .map(start -> structures.wrapAsHolder(start.getStructure())).toList();
    }

    /** What is said of {@code structure}; of itself rather than of a tag it is in, of which the best counts. Null if nothing is. */
    private Place of(Holder<Structure> structure) {
        Place own = structure.unwrapKey().map(key -> structures.get(key.location().toString())).orElse(null);
        if (own != null) return own;
        Place best = null;
        for (Map.Entry<String, Place> e : structures.entrySet()) {
            if (!e.getKey().startsWith("#")) continue;
            ResourceLocation tag = ResourceLocation.tryParse(e.getKey().substring(1));
            if (tag != null && structure.is(TagKey.create(Registries.STRUCTURE, tag)) && (best == null || e.getValue().value > best.value)) best = e.getValue();
        }
        return best;
    }

    /** How many times as much there is to be had in radiation of {@code dose} a second: as much, in none. */
    public static double radiated(double dose) {
        if (dose <= 0) return 1;
        return all.radiation.stream().filter(r -> dose >= r.dose).max(Comparator.comparingDouble(Radiated::dose)).map(Radiated::value).orElse(1.0);
    }

    /** How many times as much there is to be had behind {@code locks}: as much, behind none or ones nothing is said of. */
    public static double behind(Set<ResourceLocation> locks) {
        return locks.stream().mapToDouble(lock -> all.locks.getOrDefault(lock, 1.0)).max().orElse(1);
    }

    /** The lock of {@code locks} that counts: the one worth most, or the first by id of those alike; empty for none. */
    public static Optional<ResourceLocation> best(Set<ResourceLocation> locks) {
        return locks.stream().sorted().max(Comparator.comparingDouble(lock -> all.locks.getOrDefault(lock, 1.0)));
    }

    /** The lock categories the data says something of, by id: those a container may be marked with. */
    public static List<ResourceLocation> lockCategories() {
        return all.locks.keySet().stream().sorted().toList();
    }
}
