package dev.apoc.raid.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.collectible.Collectibles;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.extraction.Extractions;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.CorpseLoot;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.loot.LootPool;
import dev.apoc.raid.loot.LootValues;
import dev.apoc.raid.loot.MilitaryGoods;
import dev.apoc.raid.search.Quality;
import dev.apoc.raid.sortie.Intel;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.DoubleSummaryStatistics;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * Loot by value (decided item 55). Without apoc-trade, as here, nobody knows what things are worth, and it goes by their
 * quality: 2 for a common one, 10, 40, 120, 300.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class LootValueGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";

    private LootValueGameTests() {}

    private static LootPool.Entry entry(Item item, int max) {
        return new LootPool.Entry(new ItemStack(item), max, 10, Optional.empty());
    }

    /** What {@code things}, bought from {@code pool}, are worth. */
    static double worth(List<ItemStack> things, List<LootPool.Entry> pool) {
        return things.stream().mapToDouble(s -> s.getCount() * LootByValue.worth(pool.stream().filter(e -> ItemStack.isSameItemSameComponents(e.item(), s)).findFirst().orElseThrow())).sum();
    }

    /** At most six things, for no more than half as much again as there is; and the better ones only for a budget that big. */
    @GameTest(template = EMPTY)
    public static void dearThingsWantABigBudget(GameTestHelper h) {
        Item legendary = MilitaryGoods.ALL.getLast().get();
        Item mythic = Collectibles.BTX_PRO_9000.item().get();
        List<LootPool.Entry> pool = List.of(entry(Items.STONE, 8), entry(Items.STONE, 4), entry(Items.STICK, 8), entry(Items.COAL, 8), entry(Items.STRING, 8), entry(Items.PAPER, 8),
                entry(Items.BONE, 8), entry(Items.FLINT, 8), entry(Items.EXPERIENCE_BOTTLE, 2), entry(Items.GOLDEN_APPLE, 1), entry(Items.ENCHANTED_GOLDEN_APPLE, 1),
                entry(legendary, 1), entry(mythic, 1));
        RandomSource random = RandomSource.create(1);
        Map<Double, Quality> best = new LinkedHashMap<>();
        best.put(39.0, Quality.UNCOMMON);
        best.put(119.0, Quality.RARE);
        best.put(299.0, Quality.EPIC);
        best.put(549.0, Quality.LEGENDARY);
        best.put(750.0, Quality.MYTHIC);
        best.forEach((budget, quality) -> {
            Set<Quality> seen = new HashSet<>();
            for (int i = 0; i < 500; i++) {
                List<ItemStack> bought = LootByValue.spend(budget, pool, random);
                h.assertTrue(bought.size() <= LootByValue.MOST, bought.size() + " things for " + budget);
                h.assertTrue(worth(bought, pool) <= budget * 1.5, bought + " is worth " + worth(bought, pool) + ", for " + budget);
                h.assertTrue(bought.stream().map(ItemStack::getItem).distinct().count() == bought.size(), "the same twice: " + bought);
                bought.forEach(s -> seen.add(Quality.of(s)));
            }
            h.assertTrue(seen.stream().max(Comparator.naturalOrder()).orElseThrow() == quality, "for " + budget + " there are " + seen);
        });
        h.assertTrue(LootByValue.spend(1, List.of(entry(Items.STONE, 1)), random).isEmpty(), "something for less than it is worth");
        h.assertTrue(LootByValue.spend(61, List.of(entry(Items.STONE, 1)), random).isEmpty(), "a trifle");
        h.assertFalse(LootByValue.spend(59, List.of(entry(Items.STONE, 1)), random).isEmpty(), "no trifle, and it is left out");
        h.assertTrue(LootByValue.spend(100, List.of(), random).isEmpty(), "something out of nothing");
        h.succeed();
    }

    /** In radiation there is more to be had, by how much of it there is where the container stands; without any, or anybody to say, as much. */
    @GameTest(template = EMPTY)
    public static void radiationMakesItWorthMore(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ContainerType kind = ContainerTypes.get(ApocRaid.id("safe")).orElseThrow();
        double plain = LootByValue.budget(level, at, kind, 1);
        Map<Double, Double> times = new LinkedHashMap<>();
        times.put(0.0, 1.0);
        times.put(0.1, 1.3);
        times.put(3.9, 1.3);
        times.put(4.0, 1.6);
        times.put(6.9, 1.6);
        times.put(7.0, 2.0);
        times.put(500.0, 2.0);
        try {
            times.forEach((dose, value) -> {
                LootByValue.setTestRadiation((in, pos) -> in == level && pos.equals(Vec3.atCenterOf(at)) ? dose : 0);
                double budget = LootByValue.budget(level, at, kind, 1);
                h.assertTrue(Math.abs(budget - plain * value) < 1e-6, "in " + dose + " a second it is worth " + budget / plain + " times as much, not " + value);
            });
            // Where it flares, what is there goes by the worst of it and not by the moment.
            LootByValue.setTestRadiation(new RadiationQuery() {
                @Override
                public double at(ServerLevel in, Vec3 pos) {
                    return 1;
                }

                @Override
                public double most(ServerLevel in, Vec3 pos) {
                    return 7;
                }
            });
            double flaring = LootByValue.budget(level, at, kind, 1);
            h.assertTrue(Math.abs(flaring - plain * 2) < 1e-6, "where it flares it is worth " + flaring / plain + " times as much, not 2");
        } finally {
            LootByValue.setTestRadiation(null);
        }
        h.assertTrue(LootByValue.budget(level, at, kind, 1) == plain, "with nobody to say, there is radiation");
        h.succeed();
    }

    /** Where there is enough to buy, about all of the budget is spent: twice as much buys things worth twice as much. */
    @GameTest(template = EMPTY)
    public static void theBudgetIsSpent(GameTestHelper h) {
        List<LootPool.Entry> goods = MilitaryGoods.ALL.stream().map(item -> entry(item.get(), 3)).toList();
        RandomSource random = RandomSource.create(1);
        for (double budget : new double[] {20, 40, 80, 160, 320}) {
            double sum = 0;
            for (int i = 0; i < 1000; i++) sum += worth(LootByValue.spend(budget, goods, random), goods);
            h.assertTrue(sum / 1000 > budget * 0.6 && sum / 1000 < budget * 1.05, "for " + budget + " one gets " + sum / 1000 + " on average");
        }
        h.succeed();
    }

    /** What there is to be had goes by the structure: its own, or a tag's it is in; elsewhere it is little. And by the best lock. */
    @GameTest(template = EMPTY)
    public static void itGoesByThePlaceAndTheLock(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        LootValues.Place wild = LootValues.at(level, at);
        h.assertTrue(wild.value() == 0.7 && wild.theme().equals(LootPool.MILITARY), "in no structure it is " + wild);
        BlockPos in = at.offset(4000, 0, 0);
        LootValues.Place pyramid = LootValues.at(level, stands(level, in, BuiltinStructures.DESERT_PYRAMID));
        h.assertTrue(pyramid.value() == 3 && pyramid.theme().equals(LootPool.MILITARY), "in a structure it is " + pyramid);
        h.assertTrue(LootValues.at(level, in.offset(-40, 0, 0)).value() == 0.7, "beside a structure it is " + LootValues.at(level, in.offset(-40, 0, 0)));
        LootValues.Place village = LootValues.at(level, stands(level, at.offset(4400, 0, 0), BuiltinStructures.VILLAGE_PLAINS));
        h.assertTrue(village.value() == 4 && village.theme().equals(ApocRaid.id("gametest/village")), "in a structure with a tag it is " + village);
        // Those that change place are none to the world.
        LootValues.Placed moving = LootValues.placed(level, at, Optional.of(ApocRaid.id("nest_pit")));
        h.assertTrue(moving.place().value() == 2 && moving.structure().equals(Optional.of(ApocRaid.id("nest_pit"))), "in a wild nest it is " + moving);
        h.assertTrue(LootValues.placed(level, at, Optional.of(ApocRaid.id("nothing_said"))).place().value() == 0.7, "one nothing is said of counts");

        ContainerType safe = ContainerTypes.get(ApocRaid.id("safe")).orElseThrow();
        double budget = LootByValue.budget(level, at, safe, 1);
        h.assertTrue(Math.abs(budget - 20 * 0.7 * 2.5) < 1e-6, "a safe in the wilds has " + budget);
        h.assertTrue(Math.abs(LootByValue.budget(level, at, safe, 5) - budget * 1.4) < 1e-6, "in a region of tier 5 it has " + LootByValue.budget(level, at, safe, 5));

        ResourceLocation armory = ResourceLocation.parse("apoc_facility:military_armory"), purple = ResourceLocation.parse("apoc_facility:magitech_containment");
        h.assertTrue(LootValues.behind(Set.of()) == 1 && LootValues.behind(Set.of(ApocRaid.id("nothing"))) == 1, "no lock, or one nothing is said of, counts");
        h.assertTrue(LootValues.behind(Set.of(armory)) == 2 && LootValues.behind(Set.of(armory, purple)) == 5, "the best lock does not count");
        h.succeed();
    }

    /** A town is a sort of place of its own, but for the structures in it and those of its buildings something is said of. */
    @GameTest(template = EMPTY)
    public static void aTownIsAPlaceOfItsOwn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO), pyramid = stands(level, at.offset(4000, 0, 800), BuiltinStructures.DESERT_PYRAMID);
        ContainerType safe = ContainerTypes.get(ApocRaid.id("safe")).orElseThrow();
        Predicate<ChunkPos> there = Set.of(new ChunkPos(at), new ChunkPos(pyramid))::contains;
        double wild = LootByValue.budget(level, at, safe, 1);
        StandInTowns.with(there, () -> {
            LootValues.Placed street = LootValues.placed(level, at);
            h.assertTrue(street.structure().isEmpty() && street.place().equals(new LootValues.Place(1, LootPool.CIVIL)), "in a street it is " + street);
            h.assertTrue(LootValues.at(level, pyramid).value() == 3 && LootValues.at(level, pyramid).theme().equals(LootPool.MILITARY), "in a structure in a town it is " + LootValues.at(level, pyramid));
            h.assertTrue(LootValues.at(level, at.offset(64, 0, 0)).value() == 0.7, "beside a town it is " + LootValues.at(level, at.offset(64, 0, 0)));
            h.assertTrue(Math.abs(LootByValue.budget(level, at, safe, 1) - wild / 0.7) < 1e-6, "a safe in a town has " + LootByValue.budget(level, at, safe, 1));
        });
        ResourceLocation station = ApocRaid.id("gametest/station");
        StandInTowns.with(there, there, station, () -> h.assertTrue(LootValues.placed(level, at).equals(
                new LootValues.Placed(Optional.of(station), new LootValues.Place(2.5, LootPool.MILITARY))), "in a building something is said of it is " + LootValues.placed(level, at)));
        StandInTowns.with(there, there, ApocRaid.id("gametest/house"), () -> h.assertTrue(LootValues.at(level, at).equals(new LootValues.Place(1, LootPool.CIVIL)), "in another it is " + LootValues.at(level, at)));
        h.succeed();
    }

    /** A house by the road, out of any town, is what is said of it, as one in a town is; beside it, and of one nothing is said of, it is as elsewhere. */
    @GameTest(template = EMPTY)
    public static void aLoneHouseIsAPlaceOfItsOwn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO).offset(0, 0, 1200);
        BoundingBox house = BoundingBox.fromCorners(at, at.offset(8, 5, 8)), other = BoundingBox.fromCorners(at.offset(40, 0, 0), at.offset(48, 5, 8));
        ResourceLocation station = ApocRaid.id("gametest/station");
        StandInBuildings.stand(level, house, station, false);
        StandInBuildings.stand(level, other, false);
        try {
            h.assertValueEqual(LootValues.placed(level, at), new LootValues.Placed(Optional.of(station), new LootValues.Place(2.5, LootPool.MILITARY)), "what it is in a house by the road");
            LootValues.Placed wild = LootValues.placed(level, at.offset(-20, 0, 0));
            h.assertTrue(wild.structure().isEmpty() && wild.place().value() == 0.7, "beside it it is " + wild);
            h.assertValueEqual(LootValues.placed(level, at.offset(40, 0, 0)), wild, "what it is in one nothing is said of");
        } finally {
            StandInBuildings.clear(level, house);
            StandInBuildings.clear(level, other);
        }
        h.succeed();
    }

    /** What is in a car is what people had in it, be it in a town or by a road between two; other wreckage out there is the army's. */
    @GameTest(template = EMPTY)
    public static void aCarIsACarAnywhere(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        RandomSource random = RandomSource.create(1);
        ContainerType car = ContainerTypes.get(ApocRaid.id("vehicle")).orElseThrow(), wreckage = ContainerTypes.get(ApocRaid.id("wreckage")).orElseThrow();
        h.assertValueEqual(LootValues.at(level, at).theme(), LootPool.MILITARY, "the sort of place out of town");
        Set<Item> civil = LootPool.at(level, at, LootPool.CIVIL, car.sorts()).stream().map(e -> e.item().getItem()).collect(Collectors.toSet());
        Set<Item> found = new HashSet<>(), others = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            LootByValue.roll(level, at, car, 1, LootMarks.NONE, random).forEach(s -> found.add(s.getItem()));
            LootByValue.roll(level, at, wreckage, 1, LootMarks.NONE, random).forEach(s -> others.add(s.getItem()));
        }
        h.assertTrue(!found.isEmpty() && civil.containsAll(found), "in a car out of town there is " + found);
        h.assertFalse(civil.containsAll(others), "all of the wreckage out of town is of a town: this test shows nothing");
        h.succeed();
    }

    /** In a lifeboat there is a little to eat and to dress a wound with, as people had it, and always one thing more to be found or fed by; that is a flare only now and then. */
    @GameTest(template = EMPTY)
    public static void aLifeboatIsPackedForAFewDays(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ContainerType boat = ContainerTypes.get(ApocRaid.id("lifeboat")).orElseThrow();
        h.assertTrue(boat.rows() == 1 && Language.getInstance().has("apoc_raid.container_type.apoc_raid.lifeboat"), "it has " + boat.rows() + " rows, or no name");
        Set<Item> packed = LootPool.at(level, at, LootPool.CIVIL, List.of("food", "medicine")).stream().map(e -> e.item().getItem()).collect(Collectors.toSet());
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(at)).create(LootContextParamSets.CHEST);
        RandomSource random = RandomSource.create(1);
        int flares = 0;
        for (int i = 0; i < 300; i++) {
            List<ItemStack> bought = LootByValue.roll(level, at, boat, 1, LootMarks.NONE, random);
            h.assertTrue(packed.containsAll(bought.stream().map(ItemStack::getItem).toList()), "in it there is " + bought);
            List<ItemStack> more = level.getServer().reloadableRegistries().getLootTable(boat.lootTable()).getRandomItems(params, i + 1);
            h.assertTrue(more.size() == 1, "besides there is " + more);
            if (more.getFirst().is(BuiltInRegistries.ITEM.get(ApocRaid.id("signal_flare")))) flares++;
        }
        h.assertTrue(flares > 30 && flares < 90, "a flare in " + flares + " of 300");
        h.succeed();
    }

    /**
     * In a town every kind of container but an egg sac holds what people had at home and at work, and nothing the army had;
     * of what they had none of (weapons, say) there is what there is elsewhere. A corpse has the same in it as out of town.
     */
    @GameTest(template = EMPTY)
    public static void inATownThereAreCivilThings(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        RandomSource random = RandomSource.create(1);
        List<LootPool.Entry> anywhere = LootPool.at(level, at, List.of("weapon")), wildFood = LootPool.at(level, at, List.of("food")), wildGoods = LootPool.at(level, at, List.of("goods"));
        StandInTowns.with(c -> true, () -> {
            h.assertTrue(!anywhere.isEmpty() && LootPool.at(level, at, List.of("weapon")).equals(anywhere), "weapons in a town are others");
            h.assertTrue(!LootPool.at(level, at, List.of("food")).equals(wildFood), "the food in a town is the army's");
            List<LootPool.Entry> goods = LootPool.at(level, at, List.of("goods"));
            h.assertTrue(has(goods, "dry_batteries") && !has(goods, "guidance_chip"), "in a town's shops there are " + goods);
            ContainerTypes.LOADER.entries().forEach((id, kind) -> {
                if (kind.value() <= 0 || kind.sorts().isEmpty() || id.getPath().startsWith("gametest")) return;
                int full = 0;
                for (int i = 0; i < 100; i++) if (!LootByValue.roll(level, at, kind, 1, LootMarks.NONE, random).isEmpty()) full++;
                h.assertTrue(full > 90, "in a town " + (100 - full) + " in 100 have nothing: " + id);
            });
            for (int i = 0; i < 50; i++) {
                for (ItemStack s : LootByValue.roll(level, at, 200, List.of("goods"), random)) {
                    h.assertTrue(wildGoods.stream().anyMatch(e -> e.item().is(s.getItem())), "a corpse in a town has " + s);
                }
            }
        });
        h.succeed();
    }

    private static boolean has(List<LootPool.Entry> goods, String item) {
        return goods.stream().anyMatch(e -> BuiltInRegistries.ITEM.getKey(e.item().getItem()).equals(ApocRaid.id(item)));
    }

    /** A pool that names structures, an id or a tag, is for those alone. */
    @GameTest(template = EMPTY)
    public static void somePoolsAreForSomeStructures(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        List<String> sort = List.of("gametest");
        h.assertTrue(LootPool.at(level, at, sort).isEmpty(), "in no structure there is " + LootPool.at(level, at, sort));
        List<LootPool.Entry> pyramid = LootPool.at(level, stands(level, at.offset(4000, 0, 400), BuiltinStructures.DESERT_PYRAMID), sort);
        h.assertTrue(pyramid.size() == 1 && pyramid.getFirst().item().is(Items.SPONGE), "in a pyramid there is " + pyramid);
        List<LootPool.Entry> village = LootPool.at(level, stands(level, at.offset(4400, 0, 400), BuiltinStructures.VILLAGE_PLAINS), sort);
        h.assertTrue(village.size() == 1 && village.getFirst().item().is(Items.WET_SPONGE), "in a village there is " + village);
        h.succeed();
    }

    /** Whatever is found has from 0.3 to 0.9 of a new one's wear left, if it wears; a prize from 0.8. */
    @GameTest(template = EMPTY)
    public static void whatIsFoundIsWorn(GameTestHelper h) {
        Map<ItemStack, Double> worn = new IdentityHashMap<>();
        RandomSource random = RandomSource.create(1);
        List<ItemStack> found = new ArrayList<>(), prizes = new ArrayList<>();
        LootByValue.setTestWear((GunWear) Proxy.newProxyInstance(GunWear.class.getClassLoader(), new Class<?>[] {GunWear.class}, (wear, method, args) -> {
            if (!method.getName().equals("wearTo")) return method.invoke(GunWear.ABSENT, args);
            worn.put((ItemStack) args[0], (Double) args[1]);
            return null;
        }));
        try {
            for (int i = 0; i < 200; i++) {
                found.addAll(CorpseLoot.roll(h.getLevel(), h.absolutePos(BlockPos.ZERO), EntityType.STRAY, 1, random));
                prizes.addAll(LootByValue.prizes(List.of("gametest"), Set.of(ApocRaid.id("gametest/lock")), random));
            }
        } finally {
            LootByValue.setTestWear(null);
        }
        worn(h, worn, found, 0.3, 0.9);
        worn(h, worn, prizes, 0.8, 1);
        h.succeed();
    }

    private static void worn(GameTestHelper h, Map<ItemStack, Double> worn, List<ItemStack> found, double least, double most) {
        h.assertTrue(found.size() > 50 && found.stream().allMatch(worn::containsKey), "of " + found.size() + " things some have not been worn");
        DoubleSummaryStatistics left = found.stream().mapToDouble(worn::get).summaryStatistics();
        double near = (most - least) / 10;
        h.assertTrue(left.getMin() >= least && left.getMin() < least + near && left.getMax() <= most && left.getMax() > most - near, "they have left " + left);
    }

    /** A prize turns up in so many of the containers of its sort behind its lock, and in no others. */
    @GameTest(template = EMPTY)
    public static void prizesAreBehindTheirLocks(GameTestHelper h) {
        RandomSource random = RandomSource.create(1);
        Set<ResourceLocation> lock = Set.of(ApocRaid.id("gametest/lock"), ApocRaid.id("gametest/another"));
        int won = 0;
        for (int i = 0; i < 200; i++) {
            List<ItemStack> prizes = LootByValue.prizes(List.of("gametest"), lock, random);
            h.assertTrue(prizes.isEmpty() || prizes.size() == 1 && prizes.getFirst().is(Items.SPONGE), "the prize is " + prizes);
            won += prizes.size();
            h.assertTrue(LootByValue.prizes(List.of("weapon"), lock, random).isEmpty(), "a prize in a container of another sort");
            h.assertTrue(LootByValue.prizes(List.of("gametest"), Set.of(ApocRaid.id("gametest/another")), random).isEmpty(), "a prize behind another lock");
            h.assertTrue(LootByValue.prizes(List.of("gametest"), Set.of(), random).isEmpty(), "a prize behind no lock");
        }
        h.assertTrue(won > 60 && won < 140, won + " prizes in 200 containers, where there is one in two");
        h.succeed();
    }

    /** A prize for places of one theme turns up in those and nowhere else. */
    @GameTest(template = EMPTY)
    public static void somePrizesAreForSomeThemes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        RandomSource random = RandomSource.create(1);
        List<String> sort = List.of("gametest_civil");
        h.assertTrue(LootByValue.prizes(level, at, sort, Set.of(), random).isEmpty() && LootByValue.prizes(sort, Set.of(), random).isEmpty(), "a town's prize out of town");
        StandInTowns.with(c -> true, () -> h.assertTrue(LootByValue.prizes(level, at, sort, Set.of(), random).size() == 1, "no prize in a town"));
        h.succeed();
    }

    /** Has the chunks remember a structure at {@code at}; returns a place in it. */
    static BlockPos stands(ServerLevel level, BlockPos at, net.minecraft.resources.ResourceKey<Structure> kind) {
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(kind);
        ChunkPos chunk = new ChunkPos(at);
        // Any piece will do: it is only asked where it is.
        DesertPyramidPiece piece = new DesertPyramidPiece(RandomSource.create(1), chunk.getMinBlockX(), chunk.getMinBlockZ());
        level.getChunk(chunk.x, chunk.z).setStartForStructure(structure, new StructureStart(structure, chunk, 0, new PiecesContainer(List.of(piece))));
        level.getChunk(chunk.x, chunk.z).addReferenceForStructure(structure, chunk.toLong());
        return piece.getBoundingBox().getCenter().atY(piece.getBoundingBox().minY());
    }

    /** Every kind holds things of its sorts and no others, but for intel, flares and what a storm brings; of every sort there is something. */
    @GameTest(template = EMPTY)
    public static void everyKindHoldsItsSorts(GameTestHelper h) {
        Map<String, Set<Item>> sorts = LootPool.LOADER.entries().values().stream().collect(Collectors.groupingBy(LootPool::sort,
                Collectors.flatMapping(pool -> pool.items().stream().map(e -> e.item().getItem()), Collectors.toSet())));
        RegionQuery.Info region = new RegionQuery.Info(0, 0, 3, Optional.empty(), SurgePhase.CALM, false, 0);
        // In a region of its own, as so much loot leaves it depleted.
        BlockPos at = RegionPos.of(h.absolutePos(BlockPos.ZERO)).offset(40, 40).center(0);
        for (ResourceLocation id : ContainerTypes.BUILT_IN) {
            ContainerType kind = ContainerTypes.get(id).orElseThrow();
            h.assertTrue(kind.value() > 0 && !kind.sorts().isEmpty(), id + " holds nothing");
            Set<Item> besides = Set.of(Intel.FIELD_NOTES.get(), Extractions.SIGNAL_FLARE.get(), Disasters.ASH_CRYSTAL.get());
            Set<Item> may = new HashSet<>();
            for (String sort : kind.sorts()) {
                h.assertTrue(sorts.containsKey(sort), id + " holds a sort there is nothing of: " + sort);
                may.addAll(sorts.get(sort));
            }
            int things = 0;
            for (int i = 0; i < 50; i++) {
                for (ItemStack stack : LootContainerBlockEntity.roll(h.getLevel(), at, kind, kind.rows(), region, null)) {
                    if (stack.isEmpty() || besides.contains(stack.getItem())) continue;
                    things++;
                    h.assertTrue(may.contains(stack.getItem()), id + " held " + stack);
                }
            }
            h.assertTrue(things > 0, "fifty of " + id + " held nothing");
        }
        h.succeed();
    }


    /** The goods have a name and say something of themselves. */
    @GameTest(template = EMPTY)
    public static void theGoodsHaveNames(GameTestHelper h) {
        for (var item : MilitaryGoods.ALL) {
            String key = item.get().getDescriptionId();
            h.assertTrue(Language.getInstance().has(key) && Language.getInstance().has(key + ".desc"), key + " is not in the languages");
        }
        h.succeed();
    }

    /**
     * Not a test: with {@code -PlootMeasure} it logs what each kind of container holds in each sort of place, a thousand
     * rolls each. For the real prices put apoc-trade's jar in {@code run/mods}; for guns, with {@code -PcompatTests} too,
     * it and TaCZ's in {@code run/compat/mods}.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2000)
    public static void measure(GameTestHelper h) {
        if (System.getProperty("apoc.raid.loot_measure") != null) {
            Map<String, Double> places = new LinkedHashMap<>();
            places.put("wild 0.7", 0.7);
            places.put("outpost 1 old watch_outpost", 1.0);
            places.put("camp 1.2 old small_camp", 1.2);
            places.put("strongpoint 1.5 old cold_war", 1.5);
            places.put("base 2 old cold_war modern", 2.0);
            places.put("bunker 2.5 modern", 2.5);
            places.put("outpost+storage 1.5 old watch_outpost", 1.5);
            places.put("strongpoint+armory 3 old cold_war", 3.0);
            places.put("base+green/armory 4 old cold_war modern", 4.0);
            places.put("base+yellow 5 old cold_war modern", 5.0);
            places.put("base+blue 6 old cold_war modern", 6.0);
            places.put("bunker+armory 5 modern", 5.0);
            places.put("bunker+red 10 modern", 10.0);
            places.put("bunker+purple 12.5 modern", 12.5);
            places.put("bunker+purple+radiation 16.25 modern", 16.25);
            RandomSource random = RandomSource.create(1);
            places.forEach((place, times) -> {
                StringBuilder line = new StringBuilder("LOOT\t" + place);
                for (ResourceLocation id : ContainerTypes.BUILT_IN) {
                    ContainerType kind = ContainerTypes.get(id).orElseThrow();
                    List<LootPool.Entry> pool = pool(kind, place);
                    double budget = 20 * times * kind.value(), sum = 0;
                    int things = 0;
                    Map<String, Integer> counts = new TreeMap<>();
                    for (int i = 0; i < 1000; i++) {
                        List<ItemStack> bought = LootByValue.spend(budget, pool, random);
                        sum += worth(bought, pool);
                        things += bought.size();
                        for (ItemStack s : bought) counts.merge(called(s), 1, Integer::sum);
                        for (String any : List.of("gun ", "attachment ", "magazine ", "magazine standard ", "magazine extended ", "magazine drum ")) {
                            if (bought.stream().anyMatch(s -> called(s).startsWith(any))) counts.merge("ANY " + any, 1, Integer::sum);
                        }
                    }
                    line.append(String.format(Locale.ROOT, "\t%s %.0f/%.0f (%.1f)", id.getPath(), sum / 1000, budget, things / 1000.0));
                    List<Map.Entry<String, Integer>> top = new ArrayList<>(counts.entrySet());
                    top.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
                    LOG.info("LOOTLIST\t{}\t{}\t{}", place, id.getPath(), top.stream().limit(16).map(e -> e.getKey() + " " + e.getValue() / 10 + "%").collect(Collectors.joining(", ")));
                }
                LOG.info(line.toString());
            });
            for (LootPool pool : LootPool.LOADER.entries().values()) {
                LOG.info("LOOTWORTH\t{}\t{}", pool.sort(), pool.items().stream().map(e -> called(e.item()) + " "
                        + String.format(Locale.ROOT, "%.1f", LootByValue.worth(e))).collect(Collectors.joining(", ")));
            }
        }
        h.succeed();
    }

    /** Everything of the kind's sorts in a place whose name says which guns it has, and which structure it is if that matters. */
    private static List<LootPool.Entry> pool(ContainerType kind, String place) {
        return LootPool.LOADER.entries().values().stream().filter(p -> p.theme().equals(LootPool.MILITARY) && kind.sorts().contains(p.sort()))
                .filter(p -> p.structures().isEmpty() || p.structures().stream().anyMatch(s -> List.of(place.split(" ")).contains(s.id().getPath().replace("guns/", ""))))
                .flatMap(p -> p.items().stream()).toList();
    }

    /** What a thing is: for a gun mod's, which. */
    private static String called(ItemStack stack) {
        CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        for (String kind : List.of("GunId", "AmmoId", "AttachmentId")) {
            if (data.contains(kind)) return kind.replace("Id", "").toLowerCase(Locale.ROOT) + " " + data.getString(kind);
        }
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (!path.equals("magazine")) return path;
        String which = MagazineGameTests.which(stack);
        int size = which.lastIndexOf(' ');
        return path + which.substring(size) + " " + which.substring(0, size);
    }
}
