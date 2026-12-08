package dev.apoc.lib.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.List;
import java.util.Optional;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** The condition types every apoc mod can count on. */
public final class Conditions {
    private static final Codec<List<Condition>> LIST = Codec.lazyInitialized(() -> Condition.CODEC.listOf(1, Integer.MAX_VALUE));

    private Conditions() {}

    /** {@code apoc:all_of}: every one of several conditions. */
    public record AllOf(List<Condition> conditions) implements Condition {
        public static final MapCodec<AllOf> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                LIST.fieldOf("conditions").forGetter(AllOf::conditions)
        ).apply(i, AllOf::new));

        @Override
        public MapCodec<AllOf> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return conditions.stream().allMatch(c -> c.test(player));
        }
    }

    /** {@code apoc:any_of}: at least one of several conditions. */
    public record AnyOf(List<Condition> conditions) implements Condition {
        public static final MapCodec<AnyOf> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                LIST.fieldOf("conditions").forGetter(AnyOf::conditions)
        ).apply(i, AnyOf::new));

        @Override
        public MapCodec<AnyOf> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return conditions.stream().anyMatch(c -> c.test(player));
        }
    }

    /** {@code apoc:not}. */
    public record Not(Condition condition) implements Condition {
        public static final MapCodec<Not> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.lazyInitialized(() -> Condition.CODEC).fieldOf("condition").forGetter(Not::condition)
        ).apply(i, Not::new));

        @Override
        public MapCodec<Not> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            return !condition.test(player);
        }
    }

    /**
     * {@code apoc:advancement}: the player has an advancement. Every apoc milestone is an advancement (design: coupling
     * rule 5), so this is how data waits on one.
     */
    public record Advancement(ResourceLocation advancement) implements Condition {
        public static final MapCodec<Advancement> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("advancement").forGetter(Advancement::advancement)
        ).apply(i, Advancement::new));

        @Override
        public MapCodec<Advancement> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            AdvancementHolder holder = player.server.getAdvancements().get(advancement);
            return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
        }
    }

    /**
     * {@code apoc:region}: the region the player stands in, through {@link RegionQuery}. Every field is optional; one
     * left out matches anything. Without apoc-raid every place is a neutral tier-1 region with no type.
     */
    public record Region(Optional<Integer> minTier, Optional<Integer> maxTier, List<ResourceLocation> types,
                         List<SurgePhase> surge, Optional<Boolean> safeZone) implements Condition {
        public static final MapCodec<Region> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.intRange(1, 5).optionalFieldOf("min_tier").forGetter(Region::minTier),
                Codec.intRange(1, 5).optionalFieldOf("max_tier").forGetter(Region::maxTier),
                ResourceLocation.CODEC.listOf().optionalFieldOf("types", List.of()).forGetter(Region::types),
                SurgePhase.CODEC.listOf().optionalFieldOf("surge", List.of()).forGetter(Region::surge),
                Codec.BOOL.optionalFieldOf("safe_zone").forGetter(Region::safeZone)
        ).apply(i, Region::new));

        @Override
        public MapCodec<Region> codec() {
            return CODEC;
        }

        @Override
        public boolean test(ServerPlayer player) {
            RegionQuery.Info r = RegionQuery.get().at(player.serverLevel(), player.blockPosition());
            if (minTier.isPresent() && r.tier() < minTier.get()) return false;
            if (maxTier.isPresent() && r.tier() > maxTier.get()) return false;
            if (!types.isEmpty() && (r.regionType().isEmpty() || !types.contains(r.regionType().get()))) return false;
            if (!surge.isEmpty() && !surge.contains(r.surge())) return false;
            return safeZone.isEmpty() || safeZone.get() == r.safeZone();
        }
    }
}
