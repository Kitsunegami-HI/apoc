package dev.apoc.city.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.KeepOff;
import dev.apoc.city.lost.Land;
import dev.apoc.city.lost.Seeds;
import dev.apoc.city.lost.TownProfile;
import dev.apoc.city.lost.Towns;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.config.ProfileSetup;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.highway.ApproximateCityPotential;
import mcjty.lostcities.worldgen.highway.HighwayHub;
import mcjty.lostcities.worldgen.highway.HighwayRoute;
import mcjty.lostcities.worldgen.highway.HighwaySegment;
import mcjty.lostcities.worldgen.highway.HubKey;
import mcjty.lostcities.worldgen.lost.City;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** Where towns are, in the ordinary world of several seeds ({@link NoiseWorld}): The Lost Cities' own code, with our changes in it. */
@GameTestHolder(ApocCity.MODID)
@PrefixGameTestTemplate(false)
public final class TownGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    private static final long[] SEEDS = {1, 20261223, -7262640381236L, 4242};
    /** Half the side of the square of chunks looked over: 6 by 6 regions. */
    private static final int HALF = 96;
    private static final int SEA = 62;

    private static LostCityProfile profile() {
        return ProfileSetup.STANDARD_PROFILES.get(TownProfile.NAME);
    }

    @GameTest(template = EMPTY)
    public static void everyChangeWentIn(GameTestHelper h) {
        for (Hook hook : Hook.values()) h.assertTrue(hook.on(), hook + " is off");
        h.succeed();
    }

    /**
     * As a world is left The Lost Cities throws away what it has worked out, with its class locked. That may not wait for a
     * chunk whose style is being worked out: the chunk may be waiting for the same lock.
     */
    @GameTest(template = EMPTY, batch = "city_leave")
    public static void leavingDoesNotWaitForATownBeingMade(GameTestHelper h) throws InterruptedException {
        CountDownLatch working = new CountDownLatch(1), left = new CountDownLatch(1);
        IDimensionInfo busy = (IDimensionInfo) Proxy.newProxyInstance(IDimensionInfo.class.getClassLoader(), new Class<?>[] {IDimensionInfo.class}, (p, method, args) -> {
            working.countDown();
            left.await();
            throw new CancellationException();
        });
        Thread chunk = new Thread(() -> {
            try {
                City.getCityStyle(new ChunkCoord(Level.OVERWORLD, 1_000_003, 1_000_003), busy, profile());
            } catch (CancellationException done) {
                // the chunk is not wanted, only that it was at work
            }
        }, "a chunk of a town");
        Thread leaving = new Thread(City::cleanCache, "leaving");
        try {
            chunk.start();
            h.assertTrue(working.await(10, TimeUnit.SECONDS), "no style was worked out");
            leaving.start();
            leaving.join(5000);
            h.assertFalse(leaving.isAlive(), "leaving waits for a chunk that is being made");
        } finally {
            left.countDown();
            chunk.join(5000);
        }
        h.succeed();
    }

    /** About a tenth of the dry land of the ordinary world is town, taken over a few seeds, and every world has some. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aboutATenthOfTheLandIsTown(GameTestHelper h) {
        int town = 0, dry = 0, all = 0;
        for (long seed = 1; seed <= 8; seed++) {
            NoiseWorld world = new NoiseWorld(h.getLevel(), seed, profile());
            int here = 0;
            // Three chunks by three have one height: one of them stands for all.
            for (int x = -HALF; x < HALF; x += 3) {
                for (int z = -HALF; z < HALF; z += 3) {
                    all++;
                    if (Towns.land(world, x, z)) here++;
                    if ((x + z) % 2 == 0 && world.getHeightmap(x, z).getHeight() >= SEA) dry += 2;
                }
            }
            town += here;
            h.assertTrue(here > 0, "the world of seed " + seed + " has no town for 1500 blocks each way");
        }
        LOG.info("Town land: {} % of the dry land, {} % of the world", Math.round(town * 1000.0 / dry) / 10.0, Math.round(town * 1000.0 / all) / 10.0);
        h.assertTrue(town > 0.08 * dry && town < 0.13 * dry, "town is " + 100.0 * town / dry + " % of the dry land");
        h.succeed();
    }

    /** Every world has its own towns; the same world has the same ones, however often it is made. */
    @GameTest(template = EMPTY)
    public static void townsFollowTheSeed(GameTestHelper h) {
        Map<Long, Set<Land.Centre>> towns = new HashMap<>();
        for (long seed : SEEDS) {
            Set<Land.Centre> here = Set.copyOf(Land.centres(new NoiseWorld(h.getLevel(), seed, profile()), -HALF, -HALF, HALF, HALF));
            h.assertValueEqual(Set.copyOf(Land.centres(new NoiseWorld(h.getLevel(), seed, profile()), -HALF, -HALF, HALF, HALF)), here, "the towns of the same world");
            towns.values().forEach(other -> h.assertTrue(here.stream().noneMatch(other::contains), "two worlds have a town in common"));
            towns.put(seed, here);
            // As thrown by The Lost Cities by itself, a chunk is a centre in every world or in none.
            for (Land.Centre c : here) {
                h.assertTrue(c.radius() >= profile().CITY_MINRADIUS && c.radius() <= profile().CITY_MAXRADIUS, "a town of radius " + c.radius());
                h.assertTrue(here.stream().noneMatch(o -> o != c && Math.hypot(o.x() - c.x(), o.z() - c.z()) < Seeds.APART), "another town right by the one at " + c);
            }
        }
        h.succeed();
    }

    /** No town where the ark's camp goes: at the middle of a region and at the spawn; and towns do come up to it. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void townsKeepOffTheCamps(GameTestHelper h) {
        boolean near = false;
        for (long seed : SEEDS) {
            NoiseWorld world = new NoiseWorld(h.getLevel(), seed, profile());
            for (int rx = -3; rx < 3; rx++) {
                for (int rz = -3; rz < 3; rz++) {
                    ChunkPos middle = new ChunkPos(new BlockPos(rx * 512 + 256, 0, rz * 512 + 256));
                    // The camp is 45 across, with a slope of 12 round it: three chunks each way from the middle's corner.
                    for (int dx = -3; dx <= 2; dx++) for (int dz = -3; dz <= 2; dz++)
                        h.assertTrue(!Towns.land(world, middle.x + dx, middle.z + dz), "town land in the middle of region " + rx + " " + rz + " of seed " + seed);
                    for (int d = -6; d < 6; d++) near |= Towns.land(world, middle.x + d, middle.z - 6) || Towns.land(world, middle.x - 6, middle.z + d);
                }
            }
            ChunkPos spawn = new ChunkPos(world.spawn());
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++)
                h.assertTrue(!Towns.land(world, spawn.x + dx, spawn.z + dz), "town land at the spawn of seed " + seed);
        }
        h.assertTrue(near, "no town comes near any middle: this test shows nothing");
        h.succeed();
    }

    /**
     * The two that throw for the towns, the one that builds them and the one that plans the highways, find the same ones,
     * by our profile and by one a player may pick; and what is land is, in whatever order the chunks are asked about.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void everybodyGetsTheSameAnswer(GameTestHelper h) {
        for (LostCityProfile profile : List.of(profile(), ProfileSetup.STANDARD_PROFILES.get("default"))) {
            NoiseWorld world = new NoiseWorld(h.getLevel(), SEEDS[0], profile), again = new NoiseWorld(h.getLevel(), SEEDS[0], profile);
            ApproximateCityPotential planner = new ApproximateCityPotential(SEEDS[0], profile);
            Set<ChunkPos> town = new HashSet<>();
            for (int x = -40; x < 40; x++) {
                for (int z = -40; z < 40; z++) {
                    h.assertValueEqual(planner.getPotential(x, z) > 0, !Land.reaching(world, x, z).isEmpty(), "a town for the highways at chunk " + x + " " + z);
                    if (!Towns.land(world, x, z)) continue;
                    town.add(new ChunkPos(x, z));
                    h.assertTrue(Land.strongest(world, x, z) != null, "town land of no town at chunk " + x + " " + z);
                }
            }
            for (int x = 39; x >= -40; x--) for (int z = 39; z >= -40; z--)
                h.assertValueEqual(Towns.land(again, x, z), town.contains(new ChunkPos(x, z)), "town land at chunk " + x + " " + z + " asked from the other end");
            h.assertTrue(!town.isEmpty(), "no town at all here by " + profile.getName());
        }
        h.succeed();
    }

    /** By another profile there are as many towns as it says: they are kept apart by ours alone. */
    @GameTest(template = EMPTY)
    public static void anotherProfileKeepsItsTowns(GameTestHelper h) {
        LostCityProfile theirs = ProfileSetup.STANDARD_PROFILES.get("default");
        int side = 2 * HALF + 1, found = Land.centres(new NoiseWorld(h.getLevel(), SEEDS[0], theirs), -HALF, -HALF, HALF, HALF).size();
        double said = side * side * theirs.CITY_CHANCE;
        h.assertTrue(Math.abs(found - said) < 0.2 * said, found + " towns where the profile has " + Math.round(said));
        h.succeed();
    }

    /** A chunk too high or too low for the town it is by stays out of it when the ground there has been levelled. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aChunkIsTheSameAllItsLife(GameTestHelper h) {
        int high = 0, low = 0, town = 0;
        for (long seed : SEEDS) {
            NoiseWorld asked = new NoiseWorld(h.getLevel(), seed, profile()), first = new NoiseWorld(h.getLevel(), seed, profile());
            for (int x = -HALF; x < HALF; x++) {
                for (int z = -HALF; z < HALF; z++) {
                    int height = asked.getHeightmap(x, z).getHeight();
                    if (height >= profile().CITY_MINHEIGHT && height <= profile().CITY_MAXHEIGHT || Land.reaching(asked, x, z).isEmpty()) continue;
                    if (height > profile().CITY_MAXHEIGHT) high++;
                    else low++;
                    h.assertTrue(!Towns.land(asked, x, z), "town land at chunk " + x + " " + z + ", at height " + height);
                    asked.flatten(x, z);
                    h.assertTrue(!Towns.land(asked, x, z), "chunk " + x + " " + z + " is town land since it was levelled");
                    first.flatten(x, z);
                    if (Towns.land(first, x, z)) town++;
                }
            }
        }
        LOG.info("By the towns {} chunks are too high and {} too low; {} of them would be town if they were levelled before anybody asked", high, low, town);
        h.assertTrue(town > 0, "none of " + (high + low) + " chunks too high or low would be town if it were level: this test shows nothing");
        h.succeed();
    }

    /** All of a town is of the style of its centre; two towns may differ. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aTownIsOfOneStyle(GameTestHelper h) {
        LostCityProfile many = many();
        many.setWorldStyle(ApocCity.id("gametest/two_styles").toString());
        many.CITY_STYLE_THRESHOLD = -1;
        Set<String> seen = new HashSet<>();
        for (long seed : SEEDS) {
            NoiseWorld world = new NoiseWorld(h.getLevel(), seed, many);
            Map<Land.Centre, String> styles = new HashMap<>();
            for (int x = -48; x < 48; x++) {
                for (int z = -48; z < 48; z++) {
                    if (!Towns.land(world, x, z)) continue;
                    Land.Centre town = Land.strongest(world, x, z);
                    String style = City.getCityStyle(new ChunkCoord(world.getType(), x, z), world, many).getName();
                    h.assertValueEqual(style, styles.computeIfAbsent(town, t -> style), "the style of a chunk of the town at " + town);
                    seen.add(style);
                }
            }
        }
        h.assertTrue(seen.size() == 2, "towns of these styles only: " + seen);
        h.succeed();
    }

    /** With a threshold for them, the outskirts of a town whose style has none of its own are of the profile's other one, all round. */
    @GameTest(template = EMPTY)
    public static void theOutskirtsMayBeOfAnother(GameTestHelper h) {
        LostCityProfile ringed = many();
        ringed.setWorldStyle(ApocCity.id("gametest/two_styles").toString()); // of styles that have no ring of their own
        ringed.CITY_STYLE_THRESHOLD = 0.5f;
        ringed.CITY_STYLE_ALTERNATIVE = "citystyle_border";
        NoiseWorld world = new NoiseWorld(h.getLevel(), SEEDS[1], ringed);
        int inner = 0, outer = 0;
        for (int x = -60; x < 60; x++) {
            for (int z = -60; z < 60; z++) {
                if (!Towns.land(world, x, z)) continue;
                boolean border = City.getCityStyle(new ChunkCoord(world.getType(), x, z), world, ringed).getName().equals("citystyle_border");
                h.assertValueEqual(border, Land.strongest(world, x, z).reach(x, z) < 0.5f, "a chunk of the outskirts at " + x + " " + z);
                if (border) outer++;
                else inner++;
            }
        }
        h.assertTrue(inner > 0 && outer > 0, "a ring of " + outer + " chunks round " + inner);
        h.succeed();
    }

    /** Highways lead from town to town, and none crosses the middle of a region or the spawn. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void highwaysKeepOffTheCamps(GameTestHelper h) {
        int routes = 0;
        for (long seed : SEEDS) {
            NoiseWorld world = new NoiseWorld(h.getLevel(), seed, profile());
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    for (HighwayRoute route : world.getHighwayPlanner().getOwnedRoutes(new HubKey(x, z))) {
                        routes++;
                        for (HighwayHub hub : List.of(route.firstHub(), route.secondHub())) h.assertTrue(Towns.land(world, hub.chunkX(), hub.chunkZ()), "a highway to where no town is, at chunk " + hub.chunkX() + " " + hub.chunkZ());
                        for (HighwaySegment s : route.segments()) {
                            for (int i = 0; i <= Math.max(Math.abs(s.endX() - s.startX()), Math.abs(s.endZ() - s.startZ())); i++) {
                                int cx = s.startX() + i * Integer.signum(s.endX() - s.startX()), cz = s.startZ() + i * Integer.signum(s.endZ() - s.startZ());
                                h.assertTrue(!KeepOff.here(seed, cx, cz), "a highway over chunk " + cx + " " + cz + " of seed " + seed);
                            }
                        }
                    }
                }
            }
        }
        LOG.info("Highways looked at: {}", routes);
        h.assertTrue(routes > 0, "no highways at all");
        h.succeed();
    }

    /** Ours, with a town every few chunks. */
    private static LostCityProfile many() {
        LostCityProfile many = new LostCityProfile("gametest", profile().toJson(false).toString());
        many.CITY_CHANCE = 0.002;
        return many;
    }
}
