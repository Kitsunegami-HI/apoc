package dev.apoc.city.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Breaks;
import dev.apoc.city.lost.Fronts;
import dev.apoc.city.lost.Land;
import dev.apoc.city.lost.Levels;
import dev.apoc.city.lost.Lots;
import dev.apoc.city.lost.Towns;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import mcjty.lostcities.setup.CustomRegistries;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.City;
import mcjty.lostcities.worldgen.street.PlannedRoadType;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** What is planned for the lots of the towns we ship: nothing here is built. */
@GameTestHolder(ApocCity.MODID)
@PrefixGameTestTemplate(false)
public final class LotGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    /** How many towns are looked at, the nearest first. */
    private static final int TOWNS = 16;

    private static List<TownQuery.Town> towns(ServerLevel level) {
        List<TownQuery.Town> towns = TownQuery.get().towns(level, ChunkPos.ZERO, 200);
        return towns.subList(0, Math.min(TOWNS, towns.size()));
    }

    /** There are four kinds of town, and in each a dense middle, the town, and a ring of low houses and yards round it. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aTownHasAMiddleAndARing(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        float ring = of.getProfile().CITY_STYLE_THRESHOLD;
        Map<String, Integer> kinds = new HashMap<>();
        int middle = 0, town = 0, outer = 0;
        for (TownQuery.Town t : towns(level)) {
            String kind = City.getCityStyleForCityCenter(new ChunkCoord(of.getType(), t.centre().x, t.centre().z), of);
            kinds.merge(kind, 1, Integer::sum);
            for (ChunkPos c : TestTown.land(level, t)) {
                float reach = Land.strongest(of, c.x, c.z).reach(c.x, c.z);
                String style = City.getCityStyle(new ChunkCoord(of.getType(), c.x, c.z), of, of.getProfile()).getId().toString();
                h.assertValueEqual(style, kind + (reach < ring ? "_ring" : reach > 1 - ring ? "_core" : ""), "the style of chunk " + c + ", which its town reaches to " + reach);
                if (reach < ring) outer++;
                else if (reach > 1 - ring) middle++;
                else town++;
            }
        }
        LOG.info("Towns by kind: {}; {} chunks in the middle, {} between, {} of the ring", kinds, middle, town, outer);
        h.assertValueEqual(kinds.keySet(), Set.of("apoc_city:market", "apoc_city:station", "apoc_city:estate", "apoc_city:works"), "the kinds of the nearest " + TOWNS + " towns");
        h.assertTrue(middle > 0 && town > 0 && outer > middle, "a ring of " + outer + " round " + town + " and " + middle);
        h.succeed();
    }

    /**
     * A house stands by a road; a tall one by the widest; one with a second front has a road before both; and hardly ever
     * is there one like it two lots off. A building of several lots has no other of its kind near, but blocks of flats.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aHouseSuitsItsLot(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        int lots = 0, corners = 0, wide = 0, twice = 0, open = 0;
        List<String> alike = new ArrayList<>();
        for (TownQuery.Town t : towns(level)) {
            Map<ChunkPos, String> single = new HashMap<>();
            for (ChunkPos c : TestTown.land(level, t)) {
                boolean street = street(of, c);
                Optional<TownQuery.Building> found = TownQuery.get().building(level, c);
                if (found.isEmpty()) {
                    if (!street) open++;
                    continue;
                }
                TownQuery.Building b = found.get();
                if (!b.corner().equals(c)) continue;
                lots++;
                boolean one = b.width() == 1 && b.depth() == 1;
                Direction front = Direction.byName(b.id().getPath().substring(b.id().getPath().lastIndexOf('_') + 1));
                h.assertTrue(front != null, b.id() + " has no front");
                int road = road(of, b, front);
                h.assertTrue(road > 0, "no road before " + b);
                if (one ? Lots.is(of, CustomRegistries.BUILDING_REGISTRY_KEY, b.id(), Lots.WIDE_ROAD) : Lots.is(of, CustomRegistries.MULTIBUILDINGS_REGISTRY_KEY, b.id(), Lots.WIDE_ROAD_SEVERAL)) {
                    wide++;
                    h.assertValueEqual(road, PlannedRoadType.PRIMARY.ordinal(), "the road before " + b);
                }
                if (!one) continue;
                single.put(c, name(b.id()));
                Direction second = Lots.second(of, b.id(), front);
                if (second == null) continue;
                corners++;
                h.assertTrue(road(of, b, second) > 0, "no road before the second front of " + b + ", in the " + second);
            }
            for (Map.Entry<ChunkPos, String> e : single.entrySet()) {
                if (ChunkPos.rangeClosed(e.getKey(), 2).anyMatch(o -> !o.equals(e.getKey()) && e.getValue().equals(single.get(o)))) alike.add(e.getValue() + " at chunk " + e.getKey());
            }
            twice += single.size();
        }
        LOG.info("{} buildings planned, {} with a second front, {} on the widest roads only, and {} open lots; {} of {} of one lot have one like them near: {}", lots, corners, wide, open, alike.size(), twice, alike);
        h.assertTrue(lots > 400 && corners > 30 && wide > 20 && open > 40, lots + " buildings, " + corners + " at corners, " + wide + " on wide roads, " + open + " open lots");
        h.assertTrue(alike.size() * 50 < twice, alike.size() + " of " + twice + " houses have one like them near: " + alike);
        h.succeed();
    }

    /**
     * What the land of a town is used for, by belt: {@code <kind>}, {@code <kind>_core}, {@code <kind>_ring}.
     *
     * @param shut of the stretches of street that lead straight on, those with a house on neither side, on one, and on both
     */
    record Use(int streets, int houses, int open, int inner, int crossed, int beside, int[] shut) {
        static Use of(ServerLevel level, List<ChunkPos> chunks) {
            IDimensionInfo of = Towns.of(level);
            int streets = 0, houses = 0, open = 0, inner = 0, crossed = 0, beside = 0;
            int[] shut = new int[3];
            for (ChunkPos c : chunks) {
                boolean over = BuildingInfo.hasHighway(new ChunkCoord(of.getType(), c.x, c.z), of, of.getProfile());
                if (street(of, c)) {
                    streets++;
                    boolean[] on = new boolean[4], built = new boolean[4];
                    for (int i = 0; i < 4; i++) {
                        ChunkPos next = new ChunkPos(c.x + Fronts.SIDES.get(i).getStepX(), c.z + Fronts.SIDES.get(i).getStepZ());
                        on[i] = street(of, next);
                        built[i] = TownQuery.get().building(level, next).isPresent();
                    }
                    if (over) continue;
                    if (on[0] && on[2] && !on[1] && !on[3]) shut[(built[1] ? 1 : 0) + (built[3] ? 1 : 0)]++;
                    if (on[1] && on[3] && !on[0] && !on[2]) shut[(built[0] ? 1 : 0) + (built[2] ? 1 : 0)]++;
                } else if (TownQuery.get().building(level, c).isPresent()) houses++;
                else if (over) crossed++;
                else {
                    if (Fronts.SIDES.stream().anyMatch(side -> street(of, new ChunkPos(c.x + side.getStepX(), c.z + side.getStepZ())))) open++;
                    else inner++;
                    for (Direction side : new Direction[] {Direction.EAST, Direction.SOUTH}) {
                        ChunkPos next = new ChunkPos(c.x + side.getStepX(), c.z + side.getStepZ());
                        if (TownQuery.get().isTown(level, next) && !street(of, next) && TownQuery.get().building(level, next).isEmpty()) beside++;
                    }
                }
            }
            return new Use(streets, houses, open, inner, crossed, beside, shut);
        }

        @Override
        public String toString() {
            int lots = houses + open + inner + crossed, all = shut[0] + shut[1] + shut[2];
            return String.format(Locale.ROOT, "%d chunks: %.0f%% streets; of %d lots %.0f%% houses, %.0f%% open by a street, %.0f%% open inside a block, %.0f%% under a highway; %d open ones side by side; houses on both sides of %.0f%% of the streets, on one of %.0f%%",
                    streets + lots, 100.0 * streets / (streets + lots), lots, 100.0 * houses / lots, 100.0 * open / lots, 100.0 * inner / lots, 100.0 * crossed / lots, beside, 100.0 * shut[2] / all, 100.0 * shut[1] / all);
        }
    }

    /** A town is built up: a street has houses on both sides, and few lots are open. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aTownIsBuiltUp(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        Map<String, List<ChunkPos>> belts = new TreeMap<>();
        for (TownQuery.Town t : towns(level)) for (ChunkPos c : TestTown.land(level, t)) {
            String style = City.getCityStyle(new ChunkCoord(of.getType(), c.x, c.z), of, of.getProfile()).getId().getPath();
            belts.computeIfAbsent(style.endsWith("_ring") ? "ring" : style.endsWith("_core") ? "middle" : "town", k -> new ArrayList<>()).add(c);
        }
        belts.forEach((belt, chunks) -> {
            Use use = Use.of(level, chunks);
            LOG.info("The {}: {}", belt, use);
            boolean ring = belt.equals("ring");
            int lots = use.houses + use.open + use.inner + use.crossed, along = use.shut[0] + use.shut[1] + use.shut[2];
            h.assertTrue(use.open * 100 < lots * (ring ? 28 : 20), "in the " + belt + " " + use.open + " of " + lots + " lots by a street are open");
            h.assertTrue(use.shut[2] * 100 > along * (ring ? 30 : 50), "in the " + belt + " " + use.shut[2] + " of " + along + " streets have houses on both sides");
        });
        h.succeed();
    }

    /** A highway has come down once in so many chunks along it, never twice in what one sees of it; and in the same places every time. */
    @GameTest(template = EMPTY)
    public static void aHighwayIsBrokenHereAndThere(GameTestHelper h) {
        for (long seed = 1; seed <= 20; seed++) for (boolean alongX : new boolean[] {true, false}) {
            int last = -1, breaks = 0;
            for (int i = 0; i < 40 * Breaks.EVERY; i++) {
                int across = (int) (31 * seed % 50), x = alongX ? i : across, z = alongX ? across : i;
                if (!Breaks.at(seed, x, z, alongX)) continue;
                breaks++;
                h.assertTrue(last < 0 || i - last >= 6 && i - last <= 2 * Breaks.EVERY, "breaks at " + last + " and " + i);
                // Both carriageways of one highway are down, or none.
                h.assertTrue(Breaks.at(seed, alongX ? x : x + 1, alongX ? z + 1 : z, alongX), "one side of the highway alone is down at " + i);
                last = i;
            }
            h.assertValueEqual(breaks, 40, "the breaks in " + 40 * Breaks.EVERY + " chunks of seed " + seed);
        }
        h.succeed();
    }

    /**
     * A street climbs to the next level by steps as wide as itself, but no other street comes in at their side; where it
     * cannot, a stair goes up the wall. Hardly a street ends at a wall.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void streetsClimb(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        int steps = 0, stairs = 0, walls = 0;
        List<String> joined = new ArrayList<>();
        for (TownQuery.Town t : towns(level)) for (ChunkPos c : TestTown.land(level, t)) {
            BuildingInfo here = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of);
            if (!here.doesRoadExtendTo()) continue;
            var up = here.getStreetSlopeDirection();
            for (var side : mcjty.lostcities.worldgen.lost.Direction.VALUES) {
                BuildingInfo next = side.get(here);
                if (!next.doesRoadExtendTo()) continue;
                if (up != null && side.getOrientation() != up.getOrientation()) joined.add(c + " from " + side);
                if (next.cityLevel <= here.cityLevel) continue;
                if (side == up) steps++;
                else if (side == here.getActualStairDirection()) stairs++;
                else walls++;
            }
        }
        LOG.info("Where a street meets a higher one: {} go up by steps, {} by a stair up the wall, {} end there", steps, stairs, walls);
        h.assertTrue(steps > 10 && stairs > 0, "only " + steps + " streets go up by steps, and " + stairs + " by stairs");
        h.assertTrue(walls * 6 < steps + stairs, walls + " streets end at a wall, " + (steps + stairs) + " lead on");
        h.assertTrue(joined.isEmpty(), "streets come in beside steps at " + joined);
        h.succeed();
    }

    /** Steep land does not put a wall of many storeys through a town: two streets side by side are at most one level apart. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void noStreetLiesFarAboveTheNext(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        int[] streets = new int[9], lots = new int[9];
        for (TownQuery.Town t : towns(level)) for (ChunkPos c : TestTown.land(level, t)) for (Direction way : new Direction[] {Direction.EAST, Direction.SOUTH}) {
            ChunkPos next = new ChunkPos(c.x + way.getStepX(), c.z + way.getStepZ());
            if (!TownQuery.get().isTown(level, next)) continue;
            (street(of, c) && street(of, next) ? streets : lots)[Math.abs(level(of, c) - level(of, next))]++;
        }
        LOG.info("Chunks side by side by the levels between them: streets {}, others {}", Arrays.toString(streets), Arrays.toString(lots));
        h.assertTrue(streets[1] > 0, "every town is flat");
        for (int i = Levels.STEP + 1; i < streets.length; i++) h.assertTrue(streets[i] == 0, streets[i] + " streets lie " + i + " levels above the next");
        h.assertTrue(lots[2] * 50 < lots[0] + lots[1], lots[2] + " lots lie two levels above the next");
        for (int i = 4; i < lots.length; i++) h.assertTrue(lots[i] == 0, lots[i] + " lots lie " + i + " levels above the next");
        h.succeed();
    }

    /** One comes out of a house on to the street, not at the foot of a wall or on top of one. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aHouseIsAsHighAsItsStreet(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        int houses = 0;
        List<String> off = new ArrayList<>();
        for (TownQuery.Town t : towns(level)) for (ChunkPos c : TestTown.land(level, t)) {
            Optional<TownQuery.Building> found = TownQuery.get().building(level, c);
            if (found.isEmpty() || !found.get().corner().equals(c)) continue;
            TownQuery.Building b = found.get();
            houses++;
            Direction front = Direction.byName(b.id().getPath().substring(b.id().getPath().lastIndexOf('_') + 1));
            int its = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of).cityLevel;
            List<Direction> doors = new ArrayList<>(List.of(front));
            Direction second = b.width() == 1 && b.depth() == 1 ? Lots.second(of, b.id(), front) : null;
            if (second != null) doors.add(second);
            for (Direction side : doors) {
                ChunkPos from = side == Direction.WEST || side == Direction.NORTH ? c : new ChunkPos(c.x + b.width() - 1, c.z + b.depth() - 1);
                boolean there = false;
                for (int i = 0; i < (side.getAxis() == Direction.Axis.Z ? b.width() : b.depth()); i++) {
                    ChunkPos street = side.getAxis() == Direction.Axis.Z ? new ChunkPos(c.x + i, from.z + side.getStepZ()) : new ChunkPos(from.x + side.getStepX(), c.z + i);
                    there |= street(of, street) && level(of, street) == its;
                }
                if (!there) off.add(b.id() + " at " + c + " to the " + side);
            }
        }
        LOG.info("{} of {} buildings have a front whose street is on another level: {}", off.size(), houses, off);
        h.assertTrue(houses > 400 && off.size() * 100 < houses, off.size() + " of " + houses + " buildings look on to a street that is not at their door: " + off);
        h.succeed();
    }

    private static boolean street(IDimensionInfo of, ChunkPos c) {
        return of.getStreetPlanner().getRoadType(c.x, c.z) != PlannedRoadType.NONE;
    }

    private static int level(IDimensionInfo of, ChunkPos c) {
        return BuildingInfo.getCityLevel(new ChunkCoord(of.getType(), c.x, c.z), of);
    }

    private static int road(IDimensionInfo of, TownQuery.Building b, Direction side) {
        return Fronts.road(of, side, b.corner().x, b.corner().z, b.width(), b.depth());
    }

    private static String name(ResourceLocation id) {
        return id.getPath().substring(0, id.getPath().lastIndexOf('_'));
    }

    /** Where the houses are not of ours to choose, by another profile, The Lost Cities has its way. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void anotherProfileDrawsAsItDoes(GameTestHelper h) {
        ServerLevel level = TestTown.styled(h.getLevel().getServer(), "fronts");
        Set<ResourceLocation> seen = new HashSet<>();
        int off = 0;
        for (TownQuery.Town t : towns(level).subList(0, 4)) for (ChunkPos c : TestTown.land(level, t)) {
            Optional<TownQuery.Building> b = TownQuery.get().building(level, c);
            if (b.isEmpty()) continue;
            seen.add(b.get().id());
            if (Fronts.SIDES.stream().allMatch(side -> road(Towns.of(level), b.get(), side) == 0)) off++;
        }
        h.assertTrue(off > 0 && seen.size() > 2, "with " + off + " houses off the roads, of " + seen);
        h.succeed();
    }
}
