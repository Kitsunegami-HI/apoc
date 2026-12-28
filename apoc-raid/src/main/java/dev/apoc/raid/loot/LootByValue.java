package dev.apoc.raid.loot;

import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.lib.service.LockQuery;
import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.RegionProfile;
import dev.apoc.raid.region.RegionProfiles;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.Quality;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.Vec3;

/**
 * What a container holds, by what it is worth (decided item 55). It has a budget: a base, so many times as much by the
 * place it is in, by the lock it is behind, by the kind of container it is and by how dangerous it is there. That buys
 * up to {@link #MOST} things of the sorts the kind holds: a bigger budget buys dearer ones, not more. The base and the
 * lock are as whoever put the container there marked it ({@link LootMarks}), else the config's and the place's.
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

    /** The budget of an unmarked container of {@code kind} at {@code pos}, in a region of {@code tier}. */
    public static double budget(ServerLevel level, BlockPos pos, ContainerType kind, int tier) {
        return budget(level, pos, kind, tier, LootMarks.NONE);
    }

    /** The budget of a container of {@code kind} at {@code pos} marked {@code marks}, in a region of {@code tier}. */
    public static double budget(ServerLevel level, BlockPos pos, ContainerType kind, int tier, LootMarks marks) {
        return Budget.of(level, pos, kind, tier, marks).total();
    }

    /** What the place alone makes the budget at {@code pos}, in a region of {@code tier}, from the config's base (a corpse's). */
    static double budget(ServerLevel level, BlockPos pos, int tier) {
        return RaidConfig.lootBudget() * LootValues.at(level, pos).value() * danger(level, pos) * region(level, pos, tier);
    }

    /** What the region makes it worth: its tier, and what its profile says there is to find. */
    private static double region(ServerLevel level, BlockPos pos, int tier) {
        return (1 + PER_TIER * (tier - 1)) * (Regions.tracks(level) ? RegionProfiles.of(level, RegionPos.of(pos)).map(RegionProfile::loot).orElse(1.0) : 1);
    }

    /**
     * A container's budget and what makes it: base × structure × lock × container × danger × region.
     *
     * @param base       the base, as marked or the config's
     * @param baseMarked whether it is marked
     * @param locks      the locks it is behind, as marked or as the place's
     * @param lockMarked whether the lock is marked
     * @param lock       what the best of {@code locks} makes it worth
     * @param placed     the structure it is in, and what that makes it worth
     * @param kind       what its kind makes it worth
     * @param danger     what the danger there makes it worth
     * @param tier       the region's tier, and {@code region} what that and the region's profile make it worth
     */
    public record Budget(double base, boolean baseMarked, Set<ResourceLocation> locks, boolean lockMarked, double lock,
                         LootValues.Placed placed, double kind, double danger, int tier, double region) {
        public static Budget of(ServerLevel level, BlockPos pos, ContainerType kind, int tier, LootMarks marks) {
            Set<ResourceLocation> locks = marks.locks(level, pos);
            return new Budget(marks.budgetBase(), marks.base().isPresent(), locks, marks.lock().isPresent(), LootValues.behind(locks),
                    LootValues.placed(level, pos), kind.value(), LootByValue.danger(level, pos), tier, LootByValue.region(level, pos, tier));
        }

        public double total() {
            return base * placed.place().value() * lock * kind * danger * region;
        }
    }

    /** What the GameTests ask instead (there is no apoc-facility there); null for the real one. */
    private static @Nullable LockQuery testLocks;

    /** For the GameTests: {@code query} in place of apoc-facility's; null to take it away. */
    public static void setTestLocks(@Nullable LockQuery query) {
        testLocks = query;
    }

    /** Who says which locks shut a place in: apoc-facility, or the GameTests' stand-in. */
    static LockQuery lockQuery() {
        return testLocks != null ? testLocks : LockQuery.get();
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

    /** How many times as much there is to be had for the danger of the place: its radiation, as bad as it ever gets there. */
    private static double danger(ServerLevel level, BlockPos pos) {
        RadiationQuery radiation = testRadiation != null ? testRadiation : RadiationQuery.places();
        return LootValues.radiated(radiation.most(level, Vec3.atCenterOf(pos)));
    }

    /** What a container of {@code kind} at {@code pos}, marked {@code marks}, holds: what its budget buys, and prizes behind its lock. */
    public static List<ItemStack> roll(ServerLevel level, BlockPos pos, ContainerType kind, int tier, LootMarks marks, RandomSource random) {
        if (kind.value() <= 0 || kind.sorts().isEmpty()) return List.of();
        List<ItemStack> all = new ArrayList<>(buy(budget(level, pos, kind, tier, marks), LootPool.at(level, pos, theme(level, pos, kind), kind.sorts()), random));
        all.addAll(prizes(kind.sorts(), marks.locks(level, pos), theme(level, pos, kind), LootValues.structures(level, pos), random));
        return all;
    }

    /** What sort of place the things in a container of {@code kind} at {@code pos} are of. */
    private static ResourceLocation theme(ServerLevel level, BlockPos pos, ContainerType kind) {
        return kind.theme().orElseGet(() -> LootValues.at(level, pos).theme());
    }

    /** What turns up besides, whatever it is worth, in a container of these {@code sorts} at {@code pos} behind {@code locks}. */
    public static List<ItemStack> prizes(ServerLevel level, BlockPos pos, List<String> sorts, Set<ResourceLocation> locks, RandomSource random) {
        return prizes(sorts, locks, LootValues.at(level, pos).theme(), LootValues.structures(level, pos), random);
    }

    /** The same in no structure and out of town. */
    public static List<ItemStack> prizes(List<String> sorts, Set<ResourceLocation> locks, RandomSource random) {
        return prizes(sorts, locks, LootPool.MILITARY, List.of(), random);
    }

    private static List<ItemStack> prizes(List<String> sorts, Set<ResourceLocation> locks, ResourceLocation theme, List<Holder<Structure>> in, RandomSource random) {
        List<ItemStack> prizes = new ArrayList<>();
        for (LootPrize prize : LootPrize.of(sorts, locks, theme, in)) {
            List<LootPool.Entry> items = known(prize.items());
            if (!items.isEmpty() && random.nextDouble() < prize.chance()) prizes.add(found(pick(items, LootPool.Entry::weight, random).item().copy(), KEPT, NEW, random));
        }
        return prizes;
    }

    /**
     * What {@code budget} buys of these {@code sorts} at {@code pos} for what is no container of the place's: a corpse, or a
     * nest's core, which has a budget of its own. Neither has it from there, so the place's theme does not matter.
     */
    public static List<ItemStack> roll(ServerLevel level, BlockPos pos, double budget, List<String> sorts, RandomSource random) {
        return buy(budget, LootPool.at(level, pos, LootPool.MILITARY, sorts), random);
    }

    /** What {@code budget} buys of {@code pool}, used as things found are. */
    public static List<ItemStack> buy(double budget, List<LootPool.Entry> pool, RandomSource random) {
        return spend(budget, known(pool), random).stream().map(stack -> found(stack, WORN, USED, random)).toList();
    }

    /** One of {@code items} by their weights, as good as new, as a prize is; empty if there is none. */
    public static Optional<ItemStack> prize(List<LootPool.Entry> items, RandomSource random) {
        List<LootPool.Entry> known = known(items);
        return known.isEmpty() ? Optional.empty() : Optional.of(found(pick(known, LootPool.Entry::weight, random).item().copy(), KEPT, NEW, random));
    }

    /** What {@code stack} is worth, all of it: where nobody knows, a guess by its quality. */
    public static double worth(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        double value = ItemValues.of(stack);
        return value > 0 ? value : guess(stack) * stack.getCount();
    }

    /** One ordinary round of what {@code gun} fires; empty if no gun mod knows it. */
    public static ItemStack round(ItemStack gun) {
        return GUNS.stream().map(guns -> guns.round(gun)).filter(stack -> !stack.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
    }

    /** A magazine for {@code gun}, full of {@code round}; empty if it takes none. */
    public static ItemStack magazine(ItemStack gun, ItemStack round) {
        return GUNS.stream().map(guns -> guns.magazine(gun, round)).filter(stack -> !stack.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
    }

    /** How many rounds are in {@code magazine}. */
    public static int holds(ItemStack magazine) {
        return GUNS.stream().mapToInt(guns -> guns.holds(magazine)).max().orElse(0);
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
            case MYTHIC -> 600;
        };
    }

    /** The least budget there must be for something of this quality to be in it. */
    private static double least(Quality quality) {
        return switch (quality) {
            case COMMON, UNCOMMON -> 0;
            case RARE -> 40;
            case EPIC -> 120;
            case LEGENDARY -> 300;
            case MYTHIC -> 550;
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
