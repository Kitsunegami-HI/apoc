package dev.apoc.raid.loot;

import dev.apoc.lib.service.ItemValues;
import dev.apoc.lib.service.LockQuery;
import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.search.Quality;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * What a container holds, by what it is worth (decided item 55). It has a budget: a base, so many times as much by the
 * place it is in, by the lock it is behind, by the kind of container it is and by how dangerous it is there. That buys
 * up to {@link #MOST} things of the sorts the kind holds: a bigger budget buys dearer ones, not more.
 */
public final class LootByValue {
    /** The most things in a container. */
    public static final int MOST = 6;
    /** A stack worth less than this part of the budget is not worth the bother. */
    private static final double TRIFLE = 30;
    /** What each tier of a region over the first adds. */
    private static final double PER_TIER = 0.1;

    /** The gun mods that are installed. */
    private static final List<GunLoot> GUNS = new CopyOnWriteArrayList<>();

    private LootByValue() {}

    public static void guns(GunLoot of) {
        GUNS.add(of);
    }

    /** The budget of a container of {@code kind} at {@code pos}, in a region of {@code tier}. */
    public static double budget(ServerLevel level, BlockPos pos, ContainerType kind, int tier) {
        return budget(level, pos, tier) * LootValues.behind(LockQuery.get().locksRound(level, pos)) * kind.value();
    }

    /** What the place alone makes the budget at {@code pos}, in a region of {@code tier}. */
    static double budget(ServerLevel level, BlockPos pos, int tier) {
        return RaidConfig.lootBudget() * LootValues.at(level, pos).value() * danger(level, pos) * (1 + PER_TIER * (tier - 1));
    }

    /** What the GameTests ask instead (there is no apoc-facility there); null for the real one. */
    private static @Nullable RadiationQuery testRadiation;

    /** For the GameTests: {@code query} in place of apoc-facility's; null to take it away. */
    public static void setTestRadiation(@Nullable RadiationQuery query) {
        testRadiation = query;
    }

    /** How many times as much there is to be had for the danger of the place: its radiation. */
    private static double danger(ServerLevel level, BlockPos pos) {
        RadiationQuery radiation = testRadiation != null ? testRadiation : RadiationQuery.get();
        return LootValues.radiated(radiation.at(level, Vec3.atCenterOf(pos)));
    }

    /** What a container of {@code kind} at {@code pos} holds. */
    static List<ItemStack> roll(ServerLevel level, BlockPos pos, ContainerType kind, int tier, RandomSource random) {
        if (kind.value() <= 0 || kind.sorts().isEmpty()) return List.of();
        return roll(level, pos, budget(level, pos, kind, tier), kind.sorts(), random);
    }

    /** What {@code budget} buys of these {@code sorts} at {@code pos}. */
    static List<ItemStack> roll(ServerLevel level, BlockPos pos, double budget, List<String> sorts, RandomSource random) {
        List<LootPool.Entry> pool = LootPool.at(level, pos, sorts).stream().filter(e -> GUNS.stream().allMatch(guns -> guns.known(e.item()))).toList();
        List<ItemStack> bought = spend(budget, pool, random);
        for (ItemStack stack : bought) GUNS.forEach(guns -> guns.found(stack, random));
        return bought;
    }

    /** What one of it is worth: where nobody knows, what the pool says, or else a guess by its quality. */
    public static double worth(LootPool.Entry entry) {
        double value = ItemValues.of(entry.item());
        return value > 0 ? value : entry.worth().orElseGet(() -> guess(entry.item()));
    }

    private static double guess(ItemStack stack) {
        return switch (Quality.of(stack)) {
            case COMMON -> 2;
            case UNCOMMON -> 10;
            case RARE -> 40;
            case EPIC -> 120;
            case LEGENDARY -> 300;
        };
    }

    /** The least budget there must be for something of this quality to be in it. */
    private static double least(Quality quality) {
        return switch (quality) {
            case COMMON, UNCOMMON -> 0;
            case RARE -> 40;
            case EPIC -> 120;
            case LEGENDARY -> 300;
        };
    }

    private record Priced(LootPool.Entry entry, double worth, Quality quality) {}

    /**
     * Buys things from {@code pool} for {@code budget}, half as much up to half as much again: at most {@link #MOST},
     * all different, each worth about its share of what is left. Trifles, next to the budget, are left out.
     */
    public static List<ItemStack> spend(double budget, List<LootPool.Entry> pool, RandomSource random) {
        double left = budget * (0.5 + random.nextDouble());
        List<Priced> shelf = new ArrayList<>(pool.stream().map(e -> new Priced(e, worth(e), Quality.of(e.item())))
                .filter(p -> budget >= least(p.quality) && p.worth * p.entry.most() >= budget / TRIFLE).toList());
        List<ItemStack> bought = new ArrayList<>();
        for (int n = MOST; n > 0; n--) {
            double money = left, share = left / n;
            shelf.removeIf(p -> p.worth > money);
            if (shelf.isEmpty()) break;
            // What could not make up half a share leaves too much over, if there is anything dearer to be had.
            List<Priced> fair = shelf.stream().filter(p -> p.worth * p.entry.most() >= share / 2).toList();
            Priced pick = pick(fair.isEmpty() ? shelf : fair, random);
            int most = Math.min(pick.entry.most(), (int) (left / pick.worth));
            int count = Math.clamp(Math.round(share * (0.5 + random.nextDouble()) / pick.worth), 1, most);
            bought.add(pick.entry.item().copyWithCount(count));
            left -= pick.worth * count;
            shelf.removeIf(p -> ItemStack.isSameItemSameComponents(p.entry.item(), pick.entry.item()));
        }
        return bought;
    }

    private static Priced pick(List<Priced> from, RandomSource random) {
        double at = random.nextDouble() * from.stream().mapToDouble(p -> p.entry.weight()).sum();
        for (Priced p : from) if ((at -= p.entry.weight()) < 0) return p;
        return from.getLast();
    }
}
