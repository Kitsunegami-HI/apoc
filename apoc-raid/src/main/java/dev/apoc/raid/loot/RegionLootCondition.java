package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.region.Regions;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.minecraft.world.phys.Vec3;

/**
 * {@code apoc_raid:region}: a loot condition on the region the loot is rolled in (from the lib's {@link RegionQuery}; a
 * neutral region until apoc-raid's region state is there), with the tier of the building there if it has one of its own
 * ({@link dev.apoc.lib.service.BuildingQuery#tierAt}). Every field is optional; an entry or pool with it is rolled
 * only when the region matches all of them. With it a container's loot table gives better finds in higher tiers, keeps
 * the rare entries for regions not yet picked over, and adds what only a surge brings.
 *
 * @param minTier      region tier at least this (1-5)
 * @param maxTier      and at most this
 * @param minMiasma    miasma at least this (0-100)
 * @param maxMiasma    and at most this
 * @param maxDepletion depletion at most this (0-100): the threshold for rare entries
 * @param surge        the surge in one of these phases; empty for any
 * @param disasters    one of these disasters on at the place (an ash storm, M2); empty for any, or none
 * @param minDisasterIntensity and at least this strong there (0-1)
 */
public record RegionLootCondition(int minTier, int maxTier, float minMiasma, float maxMiasma, float maxDepletion,
                                  List<SurgePhase> surge, List<ResourceLocation> disasters, float minDisasterIntensity)
        implements LootItemCondition {
    public static final MapCodec<RegionLootCondition> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.intRange(1, 5).optionalFieldOf("min_tier", 1).forGetter(RegionLootCondition::minTier),
            Codec.intRange(1, 5).optionalFieldOf("max_tier", 5).forGetter(RegionLootCondition::maxTier),
            Codec.floatRange(0, 100).optionalFieldOf("min_miasma", 0f).forGetter(RegionLootCondition::minMiasma),
            Codec.floatRange(0, 100).optionalFieldOf("max_miasma", 100f).forGetter(RegionLootCondition::maxMiasma),
            Codec.floatRange(0, 100).optionalFieldOf("max_depletion", 100f).forGetter(RegionLootCondition::maxDepletion),
            SurgePhase.CODEC.listOf().optionalFieldOf("surge", List.of()).forGetter(RegionLootCondition::surge),
            ResourceLocation.CODEC.listOf().optionalFieldOf("disasters", List.of()).forGetter(RegionLootCondition::disasters),
            Codec.floatRange(0, 1).optionalFieldOf("min_disaster_intensity", 0f).forGetter(RegionLootCondition::minDisasterIntensity)
    ).apply(i, RegionLootCondition::new));

    /** Without disasters. */
    public RegionLootCondition(int minTier, int maxTier, float minMiasma, float maxMiasma, float maxDepletion, List<SurgePhase> surge) {
        this(minTier, maxTier, minMiasma, maxMiasma, maxDepletion, surge, List.of(), 0);
    }

    /** The region of the roll under way on this thread, so every condition in it sees the numbers the roll uses. */
    private static final ThreadLocal<RegionQuery.Info> ROLLING = new ThreadLocal<>();

    /** Runs {@code roll} with its region conditions answering for {@code region}. */
    static <T> T during(RegionQuery.Info region, Supplier<T> roll) {
        RegionQuery.Info outer = ROLLING.get();
        ROLLING.set(region);
        try {
            return roll.get();
        } finally {
            if (outer == null) ROLLING.remove();
            else ROLLING.set(outer);
        }
    }

    public boolean matches(RegionQuery.Info region) {
        return region.tier() >= minTier && region.tier() <= maxTier
                && region.miasma() >= minMiasma && region.miasma() <= maxMiasma
                && region.depletion() <= maxDepletion
                && (surge.isEmpty() || surge.contains(region.surge()));
    }

    /**
     * Whether the disasters on at the place suit it: with none asked for, always; otherwise one of them on there, at least
     * {@code minDisasterIntensity} strong (and stronger than nothing).
     */
    public boolean matchesDisasters(List<RegionQuery.ActiveDisaster> on) {
        if (disasters.isEmpty()) return true;
        for (RegionQuery.ActiveDisaster d : on) {
            if (disasters.contains(d.disaster()) && d.intensity() > 0 && d.intensity() >= minDisasterIntensity) return true;
        }
        return false;
    }

    @Override
    public boolean test(LootContext context) {
        RegionQuery.Info region = ROLLING.get();
        @Nullable Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
        if (region == null) {
            if (origin == null) return false;
            region = Regions.ofItsBuilding(context.getLevel(), BlockPos.containing(origin));
        }
        if (!matches(region)) return false;
        if (disasters.isEmpty()) return true;
        return origin != null && matchesDisasters(RegionQuery.get().disasters(context.getLevel(), BlockPos.containing(origin)));
    }

    @Override
    public LootItemConditionType getType() {
        return Loot.REGION_CONDITION.get();
    }

    @Override
    public Set<LootContextParam<?>> getReferencedContextParams() {
        return Set.of(LootContextParams.ORIGIN);
    }
}
