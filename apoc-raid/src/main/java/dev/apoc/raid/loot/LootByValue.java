package dev.apoc.raid.loot;

import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.lib.service.LockQuery;
import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.search.Quality;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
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

    /** How much wear a gun that is found has left in it, of what a new one has: from, to. A prize is as good as new. */
    private static final double WORN = 0.3, USED = 0.9, KEPT = 0.8, NEW = 1;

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

    /** What the GameTests wear guns with instead (there is no apoc-guns there); null for the real one. */
    private static @Nullable GunWear testWear;

    /** For the GameTests: {@code wear} in place of apoc-guns'; null to take it away. */
    public static void setTestWear(@Nullable GunWear wear) {
        testWear = wear;
    }

    /** How many times as much there is to be had for the danger of the place: its radiation. */
    private static double danger(ServerLevel level, BlockPos pos) {
        RadiationQuery radiation = testRadiation != null ? testRadiation : RadiationQuery.get();
        return LootValues.radiated(radiation.at(level, Vec3.atCenterOf(pos)));
    }

    /** What a container of {@code kind} at {@code pos} holds. */
    static List<ItemStack> roll(ServerLevel level, BlockPos pos, ContainerType kind, int tier, RandomSource random) {
        if (kind.value() <= 0 || kind.sorts().isEmpty()) return List.of();
        List<ItemStack> all = new ArrayList<>(roll(level, pos, budget(level, pos, kind, tier), kind.sorts(), random));
        all.addAll(prizes(kind.sorts(), LockQuery.get().locksRound(level, pos), random));
        return all;
    }

    /** What turns up besides, whatever it is worth, in a container of these {@code sorts} behind {@code locks}. */
    public static List<ItemStack> prizes(List<String> sorts, Set<ResourceLocation> locks, RandomSource random) {
        List<ItemStack> prizes = new ArrayList<>();
        for (LootPrize prize : LootPrize.of(sorts, locks)) {
            List<LootPool.Entry> items = known(prize.items());
            if (!items.isEmpty() && random.nextDouble() < prize.chance()) prizes.add(found(pick(items, LootPool.Entry::weight, random).item().copy(), KEPT, NEW, random));
        }
        return prizes;
    }

    /** What {@code budget} buys of these {@code sorts} at {@code pos}. */
    static List<ItemStack> roll(ServerLevel level, BlockPos pos, double budget, List<String> sorts, RandomSource random) {
        return spend(budget, known(LootPool.at(level, pos, sorts)), random).stream().map(stack -> found(stack, WORN, USED, random)).toList();
    }

    private static List<LootPool.Entry> known(List<LootPool.Entry> items) {
        return items.stream().filter(e -> GUNS.stream().allMatch(guns -> guns.known(e.item()))).toList();
    }

    private static ItemStack found(ItemStack stack, double least, double most, RandomSource random) {
        GUNS.forEach(guns -> guns.found(stack, random));
        GunWear wear = testWear != null ? testWear : GunWear.get();
        wear.wearTo(stack, least + (most - least) * random.nextDouble());
        return stack;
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
            Priced pick = pick(fair.isEmpty() ? shelf : fair, p -> p.entry.weight(), random);
            int most = Math.min(pick.entry.most(), (int) (left / pick.worth));
            int count = Math.clamp(Math.round(share * (0.5 + random.nextDouble()) / pick.worth), 1, most);
            bought.add(pick.entry.item().copyWithCount(count));
            left -= pick.worth * count;
            shelf.removeIf(p -> ItemStack.isSameItemSameComponents(p.entry.item(), pick.entry.item()));
        }
        return bought;
    }

    private static <T> T pick(List<T> from, ToDoubleFunction<T> weight, RandomSource random) {
        double at = random.nextDouble() * from.stream().mapToDouble(weight).sum();
        for (T one : from) if ((at -= weight.applyAsDouble(one)) < 0) return one;
        return from.getLast();
    }
}
