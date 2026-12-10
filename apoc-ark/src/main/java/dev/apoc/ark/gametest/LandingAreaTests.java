package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ArkQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The landing area (#130), in batch {@value ArkDimensionTests#SHIP}: centred on the anchor, which is the world spawn
 * unless the config names one, and what the ark reports follows it. Where pods land inside it is in {@link PodTests}
 * and {@link StandardPodTests}.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class LandingAreaTests {
    private static final String ROOM = "gametest/room";

    private LandingAreaTests() {}

    private static boolean within(LandingArea area, WorldBorder border) {
        return area.within(border.getCenterX(), border.getCenterZ(), border.getSize());
    }

    /** With no anchor in the config, the landing area is the square of landingRadius round the world spawn. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theAnchorIsTheWorldSpawnByDefault(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        h.assertTrue(ArkConfig.defaultShip().anchor().isEmpty() && ArkConfig.defaultShip().landingRadius() == 256,
                "a freshly written config does not anchor the ark at the world spawn with a radius of 256");
        BlockPos spawn = server.overworld().getSharedSpawnPos();
        LandingArea area = LandingArea.of(server, ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER)).orElseThrow();
        h.assertTrue(area.surface() == Level.OVERWORLD && area.centerX() == spawn.getX() && area.centerZ() == spawn.getZ() && area.radius() == 256,
                "the default landing area is not round the world spawn " + spawn.toShortString() + ": " + area);
        h.assertTrue(area.contains(spawn) && area.contains(spawn.offset(256, 0, -256)) && area.contains(spawn.offset(-256, 0, 256)),
                "the default landing area does not reach 256 blocks each way from the spawn");
        h.assertFalse(area.contains(spawn.offset(257, 0, 0)) || area.contains(spawn.offset(0, 0, -257)),
                "the default landing area reaches further than 256 blocks from the spawn");

        LandingArea named = LandingArea.of(server, ArkConfig.Ship.DEFAULT.over(Level.OVERWORLD, 1000, -2000, 64)).orElseThrow();
        h.assertTrue(named.centerX() == 1000 && named.centerZ() == -2000 && named.minX() == 936 && named.maxZ() == -1936,
                "an anchor in the config is not the middle of the landing area: " + named);
        h.succeed();
    }

    /** What the ark tells other mods (apoc-raid's camp, its regions) is the anchor and the region it is in. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theArkReportsItsAnchor(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = LandingArea.current(server).orElseThrow(() -> new IllegalStateException("no landing area"));
        Optional<GlobalPos> anchorage = ArkQuery.get().anchorage(server);
        h.assertTrue(anchorage.isPresent() && anchorage.get().dimension() == area.surface()
                        && anchorage.get().pos().getX() == area.centerX() && anchorage.get().pos().getZ() == area.centerZ(),
                "the anchorage is not the middle of the landing area: " + anchorage + ", " + area);
        h.assertTrue(ArkQuery.get().arkRegion(server).equals(Optional.of(RegionPos.of(new BlockPos(area.centerX(), 0, area.centerZ())))),
                "the ark's region is not the one its anchor is in");
        h.succeed();
    }

    /**
     * The ark's regions are every region the landing area reaches into, and no other: each column of the area (every
     * 16th, and the edges) is in one of them, and each of them holds a column of the area. This batch's area, x and z
     * 0 to 512, reaches just into the next regions east and south.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theArksRegionsAreAllTheLandingAreaReaches(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = LandingArea.current(server).orElseThrow(() -> new IllegalStateException("no landing area"));
        Set<RegionPos> regions = ArkQuery.get().arkRegions(server);
        h.assertTrue(regions.contains(ArkQuery.get().arkRegion(server).orElseThrow()), "the ark's regions leave out the anchor's: " + regions);
        List<Integer> xs = new ArrayList<>(), zs = new ArrayList<>();
        for (int d = 0; d < 2 * area.radius(); d += 16) {
            xs.add(area.minX() + d);
            zs.add(area.minZ() + d);
        }
        xs.add(area.maxX());
        zs.add(area.maxZ());
        for (int x : xs) {
            for (int z : zs) {
                RegionPos region = RegionPos.of(new BlockPos(x, 0, z));
                h.assertTrue(regions.contains(region), "the area reaches into region " + region + " at " + x + " " + z + ", not in " + regions);
            }
        }
        int side = RegionPos.sizeBlocks();
        for (RegionPos region : regions) {
            boolean overlaps = region.minBlockX() <= area.maxX() && region.minBlockX() + side - 1 >= area.minX()
                    && region.minBlockZ() <= area.maxZ() && region.minBlockZ() + side - 1 >= area.minZ();
            h.assertTrue(overlaps, "region " + region + " is not under the landing area " + area);
        }
        if (side == 512) {
            h.assertTrue(regions.equals(Set.of(new RegionPos(0, 0), new RegionPos(1, 0), new RegionPos(0, 1), new RegionPos(1, 1))),
                    "x and z 0 to 512 reach into regions 0 and 1 each way, not " + regions);
        }
        h.succeed();
    }

    /**
     * A chunk the area's edge cuts through: sites found in it are inside the area, whatever order its columns are
     * tried in. The flat test world has somewhere to stand on every column, so without the area some would be outside.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void sitesAreFoundOnlyInsideTheArea(GameTestHelper h) {
        ServerLevel surface = h.getLevel().getServer().getLevel(Level.OVERWORLD);
        // x 4980 to 5020: chunk 311 (x 4976 to 4991) is cut by the west edge; z 680 to 720 holds chunk 43 whole.
        LandingArea area = new LandingArea(Level.OVERWORLD, 5000, 700, 20);
        LevelChunk chunk = surface.getChunk(311, 43);
        List<BlockPos> outside = new ArrayList<>(), unbounded = new ArrayList<>();
        for (int seed = 0; seed < 32; seed++) {
            LandingSites.find(chunk, RandomSource.create(seed), area::contains).filter(p -> !area.contains(p)).ifPresent(outside::add);
            LandingSites.find(chunk, RandomSource.create(seed)).filter(p -> !area.contains(p)).ifPresent(unbounded::add);
        }
        h.assertTrue(outside.isEmpty(), "sites outside the landing area: " + outside);
        h.assertFalse(unbounded.isEmpty(), "no site would have been outside the area anyway: the test shows nothing");
        h.succeed();
    }

    /** An anchor too near the edge of the world for its landing area is moved in, so all of the area is in the world. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theLandingAreaStaysInsideTheWorld(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = LandingArea.of(server, ArkConfig.Ship.DEFAULT.over(Level.OVERWORLD, 30_000_000, -29_999_900, 256)).orElseThrow();
        int limit = LandingArea.WORLD_EDGE - 256;
        h.assertTrue(area.centerX() == limit && area.centerZ() == -limit, "an anchor at the edge of the world was not moved in: " + area);
        h.assertTrue(within(area, new WorldBorder()), "the landing area reaches past the widest world border: " + area);
        h.succeed();
    }

    /**
     * Where the world border cuts the landing area, sites are found only inside the border. The border here is one of
     * the test's own, ending half way through a chunk the area holds whole; with the area alone, some would be past it.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void sitesAreFoundOnlyInsideTheWorldBorder(GameTestHelper h) {
        ServerLevel surface = h.getLevel().getServer().getLevel(Level.OVERWORLD);
        LandingArea area = new LandingArea(Level.OVERWORLD, 5000, 700, 64);
        WorldBorder border = new WorldBorder();
        // x 3984 to 4984 (that column outside): through the middle of chunk 311 (x 4976 to 4991).
        border.setCenter(4484, 700);
        border.setSize(1000);
        LevelChunk chunk = surface.getChunk(311, 43);
        Predicate<BlockPos> landable = PodLaunches.landable(area, border);
        List<BlockPos> outside = new ArrayList<>(), unbounded = new ArrayList<>();
        for (int seed = 0; seed < 32; seed++) {
            LandingSites.find(chunk, RandomSource.create(seed), landable).filter(p -> !border.isWithinBounds(p)).ifPresent(outside::add);
            LandingSites.find(chunk, RandomSource.create(seed), area::contains).filter(p -> !border.isWithinBounds(p)).ifPresent(unbounded::add);
        }
        h.assertTrue(outside.isEmpty(), "sites past the world border: " + outside);
        h.assertFalse(unbounded.isEmpty(), "no site would have been past the border anyway: the test shows nothing");
        h.assertFalse(within(area, border), "the landing area is taken as inside a border that cuts it");
        h.succeed();
    }
}
