package dev.apoc.raid.director;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * One spawn pool: {@code data/<namespace>/apoc_raid/spawn_pool/<name>.json} (M0's simplified format; the design doc's
 * raid chapter lists the fields). The director takes the entries of every pool that applies where a cluster stands and
 * picks among those that match by weight. An entry naming a mob that is not installed is skipped; a whole file for
 * another mod should carry {@code neoforge:conditions}.
 *
 * @param dimensions  where it applies; empty for everywhere
 * @param regionTypes the region types it applies in ({@code apoc:region_type} keys); empty for any, including none
 * @param minTier     lowest region tier it applies in
 * @param maxTier     highest region tier it applies in
 * @param markerOnly  the director leaves it alone: only spawn markers that name it draw from it ({@link SpawnMarkers})
 */
public record SpawnPool(List<ResourceLocation> dimensions, List<ResourceLocation> regionTypes, int minTier, int maxTier,
                        List<Entry> entries, boolean markerOnly) {
    /** One the director draws from too. */
    public SpawnPool(List<ResourceLocation> dimensions, List<ResourceLocation> regionTypes, int minTier, int maxTier, List<Entry> entries) {
        this(dimensions, regionTypes, minTier, maxTier, entries, false);
    }

    public static final Codec<SpawnPool> CODEC = RecordCodecBuilder.<SpawnPool>create(i -> i.group(
            ResourceLocation.CODEC.listOf().optionalFieldOf("dimensions", List.of()).forGetter(SpawnPool::dimensions),
            ResourceLocation.CODEC.listOf().optionalFieldOf("region_types", List.of()).forGetter(SpawnPool::regionTypes),
            Codec.intRange(1, 5).optionalFieldOf("min_tier", 1).forGetter(SpawnPool::minTier),
            Codec.intRange(1, 5).optionalFieldOf("max_tier", 5).forGetter(SpawnPool::maxTier),
            Entry.CODEC.listOf().fieldOf("entries").forGetter(SpawnPool::entries),
            Codec.BOOL.optionalFieldOf("marker_only", false).forGetter(SpawnPool::markerOnly)
    ).apply(i, SpawnPool::new)).validate(p -> p.minTier() <= p.maxTier() ? DataResult.success(p)
            : DataResult.error(() -> "min_tier " + p.minTier() + " is above max_tier " + p.maxTier()));

    public boolean appliesIn(ResourceKey<Level> dimension, RegionQuery.Info region) {
        if (markerOnly || !dimensions.isEmpty() && !dimensions.contains(dimension.location())) return false;
        if (!regionTypes.isEmpty() && region.regionType().filter(regionTypes::contains).isEmpty()) return false;
        return region.tier() >= minTier && region.tier() <= maxTier;
    }

    /**
     * @param entity    the mob, by id
     * @param weight    its share among the entries that match, 1 to {@link Entry#MAX_WEIGHT}
     * @param role      what it is there for (design doc: main, mixed in, elite, boss, ambient, scavenger): the director
     *                  first draws a role by its share ({@code DirectorRoles}), then an entry of that role by weight
     * @param time      when it may come
     * @param minMiasma lowest region miasma it comes at
     * @param maxMiasma highest region miasma it comes at
     * @param minCount  fewest that come together
     * @param maxCount  most that come together
     * @param surge     the surge phases it comes in; empty for any
     * @param indoor    whether it comes only indoors (under a roof: below the highest block that stops movement), only
     *                  outdoors, or either
     * @param sound     a sound played where it appears, for all to hear (an elite's entrance), if any
     * @param nbt       the data it has, as {@code /summon} takes it; empty for none
     * @param with      those that come with it, as one squad ({@link Member}); spawn markers alone bring them
     */
    public record Entry(ResourceLocation entity, int weight, Role role, Time time, float minMiasma, float maxMiasma,
                        int minCount, int maxCount, List<SurgePhase> surge, Indoor indoor, Optional<ResourceLocation> sound, CompoundTag nbt,
                        List<Member> with) {
        /** An entry without {@link #nbt}, alone. */
        public Entry(ResourceLocation entity, int weight, Role role, Time time, float minMiasma, float maxMiasma,
                     int minCount, int maxCount, List<SurgePhase> surge, Indoor indoor, Optional<ResourceLocation> sound) {
            this(entity, weight, role, time, minMiasma, maxMiasma, minCount, maxCount, surge, indoor, sound, new CompoundTag(), List.of());
        }

        /**
         * One that comes with another drawn from a pool ({@code with}): a squad that comes as one, such as a boss's. Each is
         * {@code entity} with {@code nbt}, of the same role; a spawn marker puts them about the first and counts them with it.
         */
        public record Member(ResourceLocation entity, CompoundTag nbt) {
            static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
                    ResourceLocation.CODEC.fieldOf("entity").forGetter(Member::entity),
                    CompoundTag.CODEC.optionalFieldOf("nbt", new CompoundTag()).forGetter(Member::nbt)
            ).apply(i, Member::new));

            /** The mob, if it is installed. */
            public Optional<EntityType<?>> type() {
                return BuiltInRegistries.ENTITY_TYPE.getOptional(entity);
            }
        }

        /** The largest weight an entry may have. */
        public static final int MAX_WEIGHT = 1_000_000;

        public static final Codec<Entry> CODEC = RecordCodecBuilder.<Entry>create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("entity").forGetter(Entry::entity),
                Codec.intRange(1, MAX_WEIGHT).optionalFieldOf("weight", 1).forGetter(Entry::weight),
                Role.CODEC.optionalFieldOf("role", Role.MAIN).forGetter(Entry::role),
                Time.CODEC.optionalFieldOf("time", Time.ANY).forGetter(Entry::time),
                Codec.floatRange(0, 100).optionalFieldOf("min_miasma", 0f).forGetter(Entry::minMiasma),
                Codec.floatRange(0, 100).optionalFieldOf("max_miasma", 100f).forGetter(Entry::maxMiasma),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("min_count", 1).forGetter(Entry::minCount),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("max_count", 1).forGetter(Entry::maxCount),
                SurgePhase.CODEC.listOf().optionalFieldOf("surge", List.of()).forGetter(Entry::surge),
                Indoor.CODEC.optionalFieldOf("indoor", Indoor.ANY).forGetter(Entry::indoor),
                ResourceLocation.CODEC.optionalFieldOf("sound").forGetter(Entry::sound),
                CompoundTag.CODEC.optionalFieldOf("nbt", new CompoundTag()).forGetter(Entry::nbt),
                Member.CODEC.listOf().optionalFieldOf("with", List.of()).forGetter(Entry::with)
        ).apply(i, Entry::new)).validate(e -> e.minCount() <= e.maxCount() ? DataResult.success(e)
                : DataResult.error(() -> e.entity() + ": min_count " + e.minCount() + " is above max_count " + e.maxCount()));

        /** A plain entry: one of {@code entity} at a time, at any time, with weight {@code weight}. */
        public static Entry of(ResourceLocation entity, int weight) {
            return new Entry(entity, weight, Role.MAIN, Time.ANY, 0, 100, 1, 1, List.of(), Indoor.ANY, Optional.empty());
        }

        /** The same entry with another role. */
        public Entry withRole(Role to) {
            return new Entry(entity, weight, to, time, minMiasma, maxMiasma, minCount, maxCount, surge, indoor, sound, nbt, with);
        }

        /** The same entry, only in these surge phases and in this place. */
        public Entry when(List<SurgePhase> phases, Indoor where) {
            return new Entry(entity, weight, role, time, minMiasma, maxMiasma, minCount, maxCount, List.copyOf(phases), where, sound, nbt, with);
        }

        /** The mob, if it is installed. */
        public Optional<EntityType<?>> type() {
            return BuiltInRegistries.ENTITY_TYPE.getOptional(entity);
        }

        /** Whether it may come now in this region (its place is checked against each spot: {@link #indoor}). */
        public boolean matches(boolean night, RegionQuery.Info region) {
            return matches(night, region, region.miasma());
        }

        /**
         * The same, reading the region's miasma as {@code miasma}: around newcomers the director chooses entries as if it
         * were lower (#87, {@code Pressure.miasmaCap}).
         */
        public boolean matches(boolean night, RegionQuery.Info region, float miasma) {
            return time.allows(night) && miasma >= minMiasma && miasma <= maxMiasma
                    && (surge.isEmpty() || surge.contains(region.surge()));
        }
    }

    public enum Role implements StringRepresentable {
        MAIN("main"), MIXED_IN("mixed_in"), ELITE("elite"), BOSS("boss"), AMBIENT("ambient"), SCAVENGER("scavenger");

        public static final Codec<Role> CODEC = StringRepresentable.fromEnum(Role::values);
        private final String name;

        Role(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** Where an entry may come: anywhere, only under a roof, or only under the open sky. */
    public enum Indoor implements StringRepresentable {
        ANY("any"), INDOORS("indoors"), OUTDOORS("outdoors");

        public static final Codec<Indoor> CODEC = StringRepresentable.fromEnum(Indoor::values);
        private final String name;

        Indoor(String name) {
            this.name = name;
        }

        public boolean allows(boolean indoors) {
            return this == ANY || (this == INDOORS) == indoors;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public enum Time implements StringRepresentable {
        ANY("any"), DAY("day"), NIGHT("night");

        public static final Codec<Time> CODEC = StringRepresentable.fromEnum(Time::values);
        private final String name;

        Time(String name) {
            this.name = name;
        }

        public boolean allows(boolean night) {
            return this == ANY || (this == NIGHT) == night;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
