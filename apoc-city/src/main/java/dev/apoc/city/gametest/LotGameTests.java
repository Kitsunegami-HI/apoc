package dev.apoc.city.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
                boolean street = of.getStreetPlanner().getRoadType(c.x, c.z) != PlannedRoadType.NONE;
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
        h.assertTrue(lots > 400 && corners > 40 && wide > 20 && open > 40, lots + " buildings, " + corners + " at corners, " + wide + " on wide roads, " + open + " open lots");
        h.assertTrue(alike.size() * 50 < twice, alike.size() + " of " + twice + " houses have one like them near: " + alike);
        h.succeed();
    }

    /** A street climbs to the next level by steps as wide as itself, but no other street comes in at their side. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void noStreetEndsBesideSteps(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        int steps = 0;
        List<String> joined = new ArrayList<>();
        for (TownQuery.Town t : towns(level)) for (ChunkPos c : TestTown.land(level, t)) {
            BuildingInfo here = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of);
            var up = here.getStreetSlopeDirection();
            if (up == null) continue;
            steps++;
            for (var side : mcjty.lostcities.worldgen.lost.Direction.VALUES) {
                BuildingInfo next = side.get(here);
                if (side.getOrientation() != up.getOrientation() && next.cityLevel == here.cityLevel && next.doesRoadExtendTo()) joined.add(c + " from " + side);
            }
        }
        LOG.info("{} streets go up by steps", steps);
        h.assertTrue(steps > 10, "only " + steps + " streets go up by steps");
        h.assertTrue(joined.isEmpty(), "streets come in beside steps at " + joined);
        h.succeed();
    }

    /** Steep land does not put a wall of many storeys through a town: two lots side by side are at most two levels apart. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void noLotLiesFarAboveTheNext(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        int[] apart = new int[9];
        for (TownQuery.Town t : towns(level)) for (ChunkPos c : TestTown.land(level, t)) for (Direction way : new Direction[] {Direction.EAST, Direction.SOUTH}) {
            ChunkPos next = new ChunkPos(c.x + way.getStepX(), c.z + way.getStepZ());
            if (TownQuery.get().isTown(level, next)) apart[Math.abs(level(of, c) - level(of, next))]++;
        }
        LOG.info("Lots side by side by the levels between them: {}", Arrays.toString(apart));
        h.assertTrue(apart[1] + apart[2] > 0, "every town is flat");
        for (int i = Levels.STEP + 1; i < apart.length; i++) h.assertTrue(apart[i] == 0, apart[i] + " lots lie " + i + " levels above the next");
        h.succeed();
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
