package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.minecraft.world.phys.Vec3;

/**
 * {@code apoc_raid:region}: a loot condition on the region the loot is rolled in (from the lib's {@link RegionQuery}; a
 * neutral region until apoc-raid's region state is there). Every field is optional; an entry or pool with it is rolled
 * only when the region matches all of them. With it a container's loot table gives better finds in higher tiers, keeps
 * the rare entries for regions not yet picked over, and adds what only a surge brings.
 *
 * @param minTier      region tier at least this (1-5)
 * @param maxTier      and at most this
 * @param minMiasma    miasma at least this (0-100)
 * @param maxMiasma    and at most this
 * @param maxDepletion depletion at most this (0-100): the threshold for rare entries
 * @param surge        the surge in one of these phases; empty for any
 */
public record RegionLootCondition(int minTier, int maxTier, float minMiasma, float maxMiasma, float maxDepletion,
                                  List<SurgePhase> surge) implements LootItemCondition {
    public static final MapCodec<RegionLootCondition> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.intRange(1, 5).optionalFieldOf("min_tier", 1).forGetter(RegionLootCondition::minTier),
            Codec.intRange(1, 5).optionalFieldOf("max_tier", 5).forGetter(RegionLootCondition::maxTier),
            Codec.floatRange(0, 100).optionalFieldOf("min_miasma", 0f).forGetter(RegionLootCondition::minMiasma),
            Codec.floatRange(0, 100).optionalFieldOf("max_miasma", 100f).forGetter(RegionLootCondition::maxMiasma),
            Codec.floatRange(0, 100).optionalFieldOf("max_depletion", 100f).forGetter(RegionLootCondition::maxDepletion),
            SurgePhase.CODEC.listOf().optionalFieldOf("surge", List.of()).forGetter(RegionLootCondition::surge)
    ).apply(i, RegionLootCondition::new));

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

    @Override
    public boolean test(LootContext context) {
        RegionQuery.Info region = ROLLING.get();
        if (region == null) {
            @Nullable Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
            if (origin == null) return false;
            region = RegionQuery.get().at(context.getLevel(), BlockPos.containing(origin));
        }
        return matches(region);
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
