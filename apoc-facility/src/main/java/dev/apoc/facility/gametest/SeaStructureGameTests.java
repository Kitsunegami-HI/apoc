package dev.apoc.facility.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityMilestones;
import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.site.Sites;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import dev.apoc.facility.worldgen.SeaStructure;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.BlockStateConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * What stands at sea ({@link SeaStructure}): where it may, on seas of any shape ({@link TestSea.Shaped}); what it writes round
 * itself, built in one of them poured into the flat world; and, made by the game itself in the ordinary world's sea, whether a
 * hold that is dry stays so. The wreck, the long hull and the jetty are of {@code tools/structures/build_sea_tests.py}.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SeaStructureGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty", BATCH = "sea";
    /** Seas are poured here, away from what the other tests build, each with a stretch of its own. */
    private static final int FAR = 9600;

    private SeaStructureGameTests() {}

    private static SeaStructure structure(GameTestHelper h, String name) {
        Structure structure = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(name));
        h.assertTrue(structure instanceof SeaStructure, name + " is no structure of the sea: " + structure);
        return (SeaStructure) structure;
    }

    private static TestSea.Shaped sea(GameTestHelper h, IntBinaryOperator depth) {
        return new TestSea.Shaped(h.getLevel().registryAccess(), Biomes.OCEAN, depth);
    }

    private static Rotation turned(StructureStart start) {
        return start.getPieces().getFirst().getRotation();
    }

    // ----- Where

    /** The rafts are in the small set with a sea that is as deep as they want, their boards level with the water; in one a block too shallow or too deep there are none. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void onlyWhereTheSeaIsDeepEnough(GameTestHelper h) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id("oyster_raft"), ApocFacility.id("sea_small"));
        SeaStructure raft = structure(h, "oyster_raft");
        int least = raft.water().least(), most = raft.water().most();
        for (int depth : new int[] {least - 1, least, most, most + 1}) {
            StructureStart start = sea(h, (x, z) -> depth).start(raft, new ChunkPos(5, -3));
            boolean may = depth >= least && depth <= most;
            h.assertTrue(start.isValid() == may, "in a sea " + depth + " deep " + (may ? "there is none" : "there is one"));
            if (may) h.assertTrue(LevelGroundStructure.groundFloor(start.getPieces()) == TestSea.LEVEL - 1, "it floats at " + LevelGroundStructure.groundFloor(start.getPieces()));
        }
        h.succeed();
    }

    /** Beside a bank a raft goes where there is water under all of it, in the chunk it was meant for or one beside it; on the bank there is none. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void keepsOffTheShallows(GameTestHelper h) {
        SeaStructure raft = structure(h, "oyster_raft");
        TestSea.Shaped sea = sea(h, (x, z) -> x + z < 0 ? 5 : 12);
        int stand = 0, none = 0, moved = 0;
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                StructureStart start = sea.start(raft, new ChunkPos(x, z));
                if (!start.isValid()) {
                    none++;
                    continue;
                }
                stand++;
                BoundingBox box = TestSea.box(start);
                h.assertTrue(box.minX() + box.minZ() >= 0, "it lies over the shallows: " + box);
                h.assertTrue(Math.abs(box.getCenter().getX() - 16 * x) <= 64 && Math.abs(box.getCenter().getZ() - 16 * z) <= 64, "it went far off: " + box + " from " + x + ", " + z);
                if (!box.intersects(16 * x, 16 * z, 16 * x + 15, 16 * z + 15)) moved++;
            }
        }
        h.assertTrue(stand > 20 && none > 20 && moved > 0, stand + " stand, " + moved + " of them in another chunk, and there is no place for " + none);
        h.succeed();
    }

    /** With land nearer than its {@code shore} says there is none; where the strait is wide enough it lies so far from either side. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void keepsOffTheShore(GameTestHelper h) {
        SeaStructure raft = structure(h, "oyster_raft");
        int shore = raft.shore();
        h.assertTrue(shore > 0, "a raft does not mind the shore");
        for (int wide : new int[] {2 * shore + 20, 2 * shore + 120}) {
            TestSea.Shaped strait = sea(h, (x, z) -> x >= 8 && x < 8 + wide ? 12 : 0);
            int stand = 0;
            for (int x = -2; x <= wide / 16 + 2; x++) {
                StructureStart start = strait.start(raft, new ChunkPos(x, 40));
                if (!start.isValid()) continue;
                stand++;
                BoundingBox box = TestSea.box(start);
                h.assertTrue(box.minX() - shore >= 8 && box.maxX() + shore < 8 + wide, "in a strait " + wide + " wide it lies at " + box);
            }
            h.assertTrue(stand > 0 == wide > 2 * shore + 60, stand + " stand in a strait " + wide + " wide");
        }
        h.succeed();
    }

    /** It is put any of the four ways, and in a channel the one that fits it: a hull 160 long lies along one that is too narrow to lie across. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void isTurnedToFit(GameTestHelper h) {
        SeaStructure raft = structure(h, "oyster_raft"), hull = structure(h, "gametest/long_hull");
        Set<Rotation> had = EnumSet.noneOf(Rotation.class);
        for (int x = 0; x < 24; x++) had.add(turned(sea(h, (bx, bz) -> 12).start(raft, new ChunkPos(9 * x, 0))));
        h.assertTrue(had.size() == 4, "of 24 rafts there are only " + had);
        int half = 24 + hull.shore() + 30;
        for (boolean alongX : new boolean[] {true, false}) {
            TestSea.Shaped channel = new TestSea.Shaped(h.getLevel().registryAccess(), Biomes.FROZEN_OCEAN, (x, z) -> Math.abs(alongX ? z : x) < half ? 14 : 0);
            int stand = 0;
            for (int k = 0; k < 12; k++) {
                for (int off = -1; off <= 1; off++) {
                    StructureStart start = channel.start(hull, alongX ? new ChunkPos(20 * k, off) : new ChunkPos(off, 20 * k));
                    if (!start.isValid()) continue;
                    stand++;
                    BoundingBox box = TestSea.box(start);
                    h.assertTrue(box.getXSpan() == (alongX ? 160 : 48) && box.getZSpan() == (alongX ? 48 : 160), "in a channel along " + (alongX ? "x" : "z") + " it lies " + box);
                    h.assertTrue(start.getPieces().size() == 4, "of its four pieces there are " + start.getPieces().size());
                }
            }
            // Icebergs are in the way of some.
            h.assertTrue(stand >= 6, "in a channel along " + (alongX ? "x" : "z") + " " + stand + " of 36 stand");
        }
        h.succeed();
    }

    /** What is for the bed stands level with it, and not where it is too uneven. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aWreckLiesOnTheBed(GameTestHelper h) {
        SeaStructure wreck = structure(h, "gametest/wreck");
        StructureStart level = sea(h, (x, z) -> 20).start(wreck, new ChunkPos(3, 3));
        h.assertTrue(level.isValid() && LevelGroundStructure.groundFloor(level.getPieces()) == TestSea.LEVEL - 20 - 1, "on a level bed 20 deep it does not lie level with it");
        // Of a slope as steep as it takes: midway up what is under it.
        TestSea.Shaped gentle = sea(h, (x, z) -> 20 + Math.floorDiv(Math.floorMod(x, 256), 24)), steep = sea(h, (x, z) -> 20 + Math.floorDiv(Math.floorMod(x, 32), 2));
        int stand = 0;
        for (int x = 1; x < 12; x++) {
            StructureStart start = gentle.start(wreck, new ChunkPos(x, 0));
            h.assertTrue(!steep.start(wreck, new ChunkPos(x, 0)).isValid(), "it lies on a bed that falls seven blocks under it");
            if (!start.isValid()) continue;
            stand++;
            BoundingBox box = TestSea.box(start);
            int low = Math.min(gentle.floor(box.minX(), 0), gentle.floor(box.maxX(), 0)), high = Math.max(gentle.floor(box.minX(), 0), gentle.floor(box.maxX(), 0));
            int ground = LevelGroundStructure.groundFloor(start.getPieces()) + 1;
            h.assertTrue(high - low <= wreck.slope() && ground >= low && ground <= high, "on a bed from " + low + " to " + high + " it lies at " + ground);
        }
        h.assertTrue(stand > 0, "nowhere on a gentle slope");
        h.succeed();
    }

    /** It keeps off what another set puts there: no raft where a monument may be; and where that set has nothing for the sea there is, it takes no notice of it. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void keepsOffMonuments(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        SeaStructure raft = structure(h, "oyster_raft"), hull = structure(h, "gametest/long_hull");
        RandomSpreadStructurePlacement monuments = (RandomSpreadStructurePlacement) registries.registryOrThrow(Registries.STRUCTURE_SET).get(ResourceLocation.withDefaultNamespace("ocean_monuments")).placement();
        ChunkPos at = monuments.getPotentialStructureChunk(7, 0, 0);
        TestSea.Shaped deep = new TestSea.Shaped(registries, Biomes.DEEP_FROZEN_OCEAN, (x, z) -> 14), shallow = sea(h, (x, z) -> 14);
        h.assertTrue(!deep.start(hull, at).isValid(), "a hull lies over a monument");
        h.assertTrue(shallow.start(raft, at).isValid(), "in a sea too shallow for monuments a raft keeps off one");
        int beside = 0;
        for (int far = 1; far <= 16; far++) {
            StructureStart start = deep.start(hull, new ChunkPos(at.x + far, at.z));
            if (!start.isValid()) continue;
            beside++;
            BoundingBox box = TestSea.box(start), monument = new BoundingBox(at.getMinBlockX() - 29, 0, at.getMinBlockZ() - 29, at.getMinBlockX() + 28, 100, at.getMinBlockZ() + 28);
            h.assertTrue(!box.intersects(monument), "it lies at " + box + ", the monument at " + monument);
        }
        h.assertTrue(beside > 0, "and nowhere beside it");
        h.succeed();
    }

    /** What {@code apart} says of how far another of our sets reaches is so of each structure in it for the same waters, with the ice round it, however it is turned and a chunk further on. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void apartIsFarEnough(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        Registry<Structure> all = registries.registryOrThrow(Registries.STRUCTURE);
        int hull = reaches(h, structure(h, "gametest/long_hull"));
        h.assertTrue(hull >= 112 && hull <= 128, "the long hull, 100 from her anchor to her bow, with 12 of ice and perhaps a chunk further on, reaches " + hull);
        for (Structure structure : all) {
            if (!(structure instanceof SeaStructure s)) continue;
            for (SeaStructure.Apart apart : s.apart()) {
                StructureSet set = registries.registryOrThrow(Registries.STRUCTURE_SET).get(apart.set());
                h.assertTrue(set != null, all.getKey(structure) + " keeps off " + apart.set() + ", which is not there");
                for (StructureSet.StructureSelectionEntry entry : set.structures()) {
                    if (!(entry.structure().value() instanceof SeaStructure other) || other.biomes().stream().noneMatch(s.biomes()::contains)) continue;
                    int far = reaches(h, other);
                    h.assertTrue(far <= apart.reach(), all.getKey(structure) + " keeps " + apart.reach() + " off " + apart.set() + ", but " + entry.structure().getRegisteredName() + " reaches " + far);
                }
            }
        }
        h.succeed();
    }

    /** How far from the corner of the chunk its set picked it may reach, any way. */
    private static int reaches(GameTestHelper h, SeaStructure structure) {
        ResourceKey<Biome> biome = structure.biomes().stream().findFirst().flatMap(Holder::unwrapKey).orElseThrow();
        TestSea.Shaped sea = new TestSea.Shaped(h.getLevel().registryAccess(), biome, (x, z) -> structure.water().least());
        int far = 0;
        for (int k = 0; k < 40; k++) {
            StructureStart start = sea.start(structure, new ChunkPos(20 * k, 7 * k));
            if (!start.isValid()) continue;
            BoundingBox box = TestSea.box(start).moved(-320 * k, 0, -112 * k);
            // In a sea as even as this it goes a chunk further on only for an iceberg.
            int moved = structure.keepsIcebergsOff() ? 0 : 16;
            far = Math.max(far, moved + Math.max(Math.max(-box.minX(), -box.minZ()), Math.max(box.maxX(), box.maxZ())) + structure.ice().map(SeaStructure.Ice::wide).orElse(0));
        }
        h.assertTrue(far > 0, "it stands nowhere");
        return far;
    }

    /** No structure of the sea reaches out of sight of the chunk it starts in, whichever way it is turned: siting one that does fails. And none near a town or a highway. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void everyOneIsSeenWhole(GameTestHelper h) {
        Registry<Structure> all = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        int seas = 0;
        for (Structure structure : all) {
            if (!(structure instanceof SeaStructure s)) continue;
            seas++;
            ResourceKey<Biome> biome = s.biomes().stream().findFirst().flatMap(Holder::unwrapKey).orElseThrow();
            TestSea.Shaped sea = new TestSea.Shaped(h.getLevel().registryAccess(), biome, (x, z) -> s.water().least());
            int stand = 0;
            for (int x = 0; x < 12; x++) {
                ChunkPos at = new ChunkPos(20 * x, 7 * x);
                StructureStart start = sea.start(structure, at);
                if (!start.isValid()) continue;
                stand++;
                StandInTowns.with(sea, c -> true, () -> h.assertTrue(!sea.start(structure, at).isValid(), all.getKey(structure) + " stands in a town"));
                StandInTowns.withRoad(sea, c -> true, () -> h.assertTrue(!sea.start(structure, at).isValid(), all.getKey(structure) + " stands under a highway"));
            }
            h.assertTrue(stand > 0, all.getKey(structure) + " stands nowhere in a sea of " + biome.location() + " " + s.water().least() + " deep");
        }
        h.assertTrue(seas >= 4, "there are but " + seas);
        h.succeed();
    }

    // ----- What it writes round itself

    /** Its legs go down to the bed, wherever that is, through water and through ice; a post is wet where water was. What is no leg stays as it is drawn. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void legsReachTheBed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        SeaStructure jetty = structure(h, "gametest/jetty");
        TestSea.Shaped sea = sea(h, (x, z) -> 12 + Math.floorMod(3 * x + 5 * z, 28));
        StructureStart start = sea.start(jetty, new ChunkPos(FAR / 16, 0));
        h.assertTrue(start.isValid(), "no jetty");
        BoundingBox box = TestSea.box(start);
        sea.pour(level, box.inflatedBy(4));
        List<BlockPos> feet = TestSea.drawn(level, start).stream().filter(c -> c.at().getY() == box.minY() && !c.state().isAir()).map(TestSea.Cell::at).toList();
        h.assertTrue(feet.size() == 6, "it has " + feet.size() + " feet");
        // An iceberg by one of them
        BlockPos berg = feet.getFirst().below(2);
        level.setBlock(berg, Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_CLIENTS);
        sea.build(level, start, false);
        int legs = 0, longest = 0;
        for (BlockPos foot : feet) {
            BlockState leg = level.getBlockState(foot);
            boolean is = !leg.is(CoastalBlocks.GANTRY_STEEL_TRUSS.get());
            h.assertTrue(leg.is(SeaStructure.LEGS) == is, leg + " is a leg: " + !is);
            int floor = sea.floor(foot.getX(), foot.getZ());
            for (int y = foot.getY() - 1; y >= floor; y--) {
                BlockState there = level.getBlockState(foot.atY(y));
                h.assertTrue(is ? there.is(leg.getBlock()) : there.is(Blocks.WATER) || foot.atY(y).equals(berg), "under the " + leg.getBlock() + " there is " + there + " at " + y + ", the bed is at " + (floor - 1));
                if (is) h.assertTrue(there.getOptionalValue(BlockStateProperties.WATERLOGGED).orElse(true), "a dry post in the water: " + there);
            }
            h.assertTrue(level.getBlockState(foot.atY(floor - 1)).is(Blocks.STONE), "it goes into the bed");
            if (!is) continue;
            legs++;
            longest = Math.max(longest, foot.getY() - floor);
        }
        h.assertTrue(legs == 5 && longest > 16, legs + " legs, the longest " + longest);
        h.assertTrue(level.getBlockState(new BlockPos(box.minX() + 5, box.minY(), box.minZ() + 4)).is(Blocks.WATER), "there is something else in the water");
        TestSea.drain(level, box.inflatedBy(4));
        h.succeed();
    }

    /**
     * The long hull in a frozen sea: thick ice all round her, no further out than it says, ragged at its edge and thinner there,
     * but where the template has open water; astern the lane she came by, of its own ice; two buoys, and a stake on the bed under
     * her. Whichever chunk is made first, it is the same to the last block.
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 600)
    public static void iceLiesRoundAHull(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        SeaStructure hull = structure(h, "gametest/long_hull");
        TestSea.Shaped sea = new TestSea.Shaped(level.registryAccess(), Biomes.FROZEN_OCEAN, (x, z) -> 14);
        StructureStart start = null;
        for (int x = 0; x < 20 && (start == null || !start.isValid()); x++) start = sea.start(hull, new ChunkPos(FAR / 16 + x, 60));
        h.assertTrue(start.isValid(), "no hull");
        BoundingBox box = TestSea.box(start), all = box.inflatedBy(60);
        int top = TestSea.LEVEL - 1;
        Map<BlockPos, BlockState> first = new HashMap<>();
        for (boolean backwards : new boolean[] {false, true}) {
            sea.pour(level, all);
            sea.build(level, start, backwards);
            for (BlockPos p : BlockPos.betweenClosed(all.minX(), top - 4, all.minZ(), all.maxX(), top + 3, all.maxZ())) {
                BlockState there = level.getBlockState(p);
                if (!backwards) first.put(p.immutable(), there);
                else h.assertTrue(first.get(p) == there, "at " + p + " there is " + there + ", and " + first.get(p) + " if the chunks are made the other way round");
            }
        }
        Map<BlockPos, BlockState> drawn = new HashMap<>();
        for (TestSea.Cell c : TestSea.drawn(level, start)) drawn.put(c.at(), c.state());
        drawn.forEach((at, state) -> h.assertTrue(level.getBlockState(at) == state, "the building has " + state + " at " + at + ", there is " + level.getBlockState(at)));
        List<BlockPos> hers = drawn.entrySet().stream().filter(e -> e.getKey().getY() == top && !e.getValue().isAir() && !e.getValue().liquid()).map(Map.Entry::getKey).toList();
        Direction astern = turned(start).rotate(Direction.EAST);
        Map<Integer, Integer> edge = new HashMap<>();
        int skirt = 0, lane = 0, thick = 0, thin = 0, shore = 0, furthest = 0;
        for (int x = all.minX(); x <= all.maxX(); x++) {
            for (int z = all.minZ(); z <= all.maxZ(); z++) {
                BlockPos at = new BlockPos(x, top, z);
                if (drawn.containsKey(at)) continue;
                BlockState there = level.getBlockState(at);
                double off = Math.sqrt(nearest(hers, x, z));
                if (there.is(Blocks.ICE)) {
                    lane++;
                    int along = astern.getAxis() == Direction.Axis.X ? (astern.getStepX() > 0 ? x - box.maxX() : box.minX() - x) : astern.getStepZ() > 0 ? z - box.maxZ() : box.minZ() - z;
                    furthest = Math.max(furthest, along);
                    continue;
                }
                boolean ice = there.is(Blocks.PACKED_ICE) || there.is(LandBlocks.SHORE_ICE.get());
                h.assertTrue(!ice || off <= 12, "ice at " + at + ", " + off + " from her");
                if (!ice) {
                    h.assertTrue(off > 2, "no ice at " + at + ", " + off + " from her: " + there);
                    continue;
                }
                skirt++;
                if (there.is(LandBlocks.SHORE_ICE.get())) shore++;
                int deep = 1;
                while (level.getBlockState(at.below(deep)).is(Blocks.PACKED_ICE)) deep++;
                h.assertTrue(deep <= 3, "the ice at " + at + " is " + deep + " deep");
                if (off <= 2 && deep == 3) thick++;
                if (off >= 8 && deep == 1) thin++;
                if (nextToWater(level, at)) edge.merge((int) off, 1, Integer::sum);
            }
        }
        LOG.info("The skirt: {} blocks, {} of them shore ice; its edge by how far it is from the hull: {}; the lane {} blocks, {} beyond the building", skirt, shore, edge, lane, furthest);
        h.assertTrue(edge.keySet().stream().filter(k -> k >= 4).count() >= 5, "its edge is no ragged one: " + edge);
        h.assertTrue(skirt > 1500 && thick > 100 && thin > 100 && shore > 100, "of " + skirt + " blocks of ice " + thick + " are thick by the hull, " + thin + " thin at the edge, " + shore + " are clear");
        h.assertTrue(lane > 400 && furthest >= 38 && furthest <= 44, "the lane has " + lane + " blocks and goes " + furthest + " beyond her");
        h.assertTrue(drawn.entrySet().stream().filter(e -> e.getKey().getY() == top && e.getValue().is(Blocks.WATER)).count() == 9, "the hole in the ice is gone");
        // It does not melt, whatever lamps there are; the game's own does.
        h.assertTrue(!Blocks.PACKED_ICE.defaultBlockState().isRandomlyTicking() && !LandBlocks.SHORE_ICE.get().defaultBlockState().isRandomlyTicking() && Blocks.ICE.defaultBlockState().isRandomlyTicking(), "the skirt can melt");
        // The buoys, turned as she is: their red plate to what was drawn as north.
        int buoys = 0, plates = 0;
        for (BlockPos p : BlockPos.betweenClosed(all.minX(), top, all.minZ(), all.maxX(), top, all.maxZ())) {
            if (drawn.containsKey(p)) continue;
            if (level.getBlockState(p).is(InteriorBlocks.TANK_SHELL.get())) buoys++;
            if (level.getBlockState(p).is(CommercialBlocks.MALL_CLADDING_RED.get()) && level.getBlockState(p.relative(turned(start).rotate(Direction.SOUTH), 2)).is(InteriorBlocks.TANK_SHELL.get())) plates++;
        }
        h.assertTrue(buoys == 16 && plates == 2, "of the two buoys " + buoys + " blocks are at the waterline, and " + plates + " look the right way");
        List<BlockPos> stakes = BlockPos.betweenClosedStream(box.minX(), TestSea.LEVEL - 45, box.minZ(), box.maxX(), top, box.maxZ()).filter(p -> level.getBlockState(p).is(Blocks.GOLD_BLOCK)).map(BlockPos::immutable).toList();
        BlockPos under = switch (turned(start)) {
            case NONE -> new BlockPos(box.minX() + 100, 0, box.minZ() + 20);
            case CLOCKWISE_90 -> new BlockPos(box.maxX() - 20, 0, box.minZ() + 100);
            case CLOCKWISE_180 -> new BlockPos(box.maxX() - 100, 0, box.maxZ() - 20);
            case COUNTERCLOCKWISE_90 -> new BlockPos(box.minX() + 20, 0, box.maxZ() - 100);
        };
        h.assertTrue(stakes.equals(List.of(under.atY(TestSea.LEVEL - 14))), "the stake on the bed is at " + stakes + ", not on it under " + under);
        TestSea.drain(level, all);
        h.succeed();
    }

    private static double nearest(List<BlockPos> hers, int x, int z) {
        double off = Double.MAX_VALUE;
        for (BlockPos p : hers) off = Math.min(off, (double) (p.getX() - x) * (p.getX() - x) + (double) (p.getZ() - z) * (p.getZ() - z));
        return off;
    }

    private static boolean nextToWater(ServerLevel level, BlockPos at) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(at.relative(d)).is(Blocks.WATER)) return true;
        return false;
    }

    // ----- In the ordinary world, made by the game

    /**
     * A wreck on the bed of the ordinary world's sea, as the game makes it: the hold that is drawn dry is dry once its chunks are
     * there, after every block of her has been told that something changed beside it, and after her chunks were let go of
     * and read from disk again; the flooded one is full, up to its pocket of air. With a plate out of her side water comes into
     * the dry one, as far as water runs from one block: a hole does not fill a hold.
     */
    @GameTest(template = EMPTY, batch = "sea_dry_hold", timeoutTicks = 6000)
    public static void aDryHoldStaysDry(GameTestHelper h) {
        SeaStructure wreck = structure(h, "gametest/wreck");
        Holder<Structure> holder = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, ApocFacility.id("gametest/wreck")));
        RandomSpreadStructurePlacement grid = new RandomSpreadStructurePlacement(12, 6, RandomSpreadType.LINEAR, 5);
        ServerLevel level = TestSea.level(h.getLevel().getServer(), "wrecks", Holder.direct(new StructureSet(holder, grid)));
        ChunkPos at = first(level, wreck, grid).orElseThrow(() -> new AssertionError("no wreck anywhere near"));
        List<ChunkPos> chunks = ChunkPos.rangeClosed(at, 4).toList();
        TestSea.make(level, chunks);
        StructureStart start = level.getChunk(at.x, at.z).getStartForStructure(wreck);
        h.assertTrue(start != null && start.isValid(), "the game did not put a wreck at " + at);
        BoundingBox box = TestSea.box(start);
        List<TestSea.Cell> drawn = TestSea.drawn(level, start);
        List<BlockPos> dry = drawn.stream().filter(c -> c.state().isAir()).map(TestSea.Cell::at).toList();
        LOG.info("A wreck at {}, {} blocks of water over her keel, turned {}: {} cells dry, {} with water in them", box.getCenter().toShortString(), TestSea.LEVEL - box.minY(), turned(start), dry.size(),
                drawn.stream().filter(c -> !c.state().getFluidState().isEmpty()).count());
        h.assertTrue(level.getBlockState(new BlockPos(box.getCenter().getX(), box.maxY() + 1, box.getCenter().getZ())).is(Blocks.WATER) && dry.size() > 500, "she does not lie under the sea");
        asDrawn(h, level, drawn, "as her chunks are made");
        h.startSequence()
                .thenWaitUntil(() -> ticking(h, level, box))
                .thenIdle(100)
                .thenExecute(() -> asDrawn(h, level, drawn, "five seconds after"))
                .thenExecute(() -> stir(level, box))
                .thenIdle(100)
                .thenExecute(() -> asDrawn(h, level, drawn, "after everything beside her stirred"))
                .thenExecute(() -> chunks.forEach(c -> level.setChunkForced(c.x, c.z, false)))
                .thenWaitUntil(() -> h.assertTrue(chunks.stream().allMatch(c -> level.getChunkSource().getChunkNow(c.x, c.z) == null), "her chunks are still there"))
                .thenExecute(() -> chunks.forEach(c -> {
                    level.setChunkForced(c.x, c.z, true);
                    level.getChunk(c.x, c.z);
                }))
                .thenExecute(() -> asDrawn(h, level, drawn, "read from disk"))
                .thenWaitUntil(() -> ticking(h, level, box))
                .thenExecute(() -> stir(level, box))
                .thenIdle(100)
                .thenExecute(() -> asDrawn(h, level, drawn, "after that, and stirred again"))
                .thenExecute(() -> {
                    // A plate out of her side, with the dry hold behind it and the sea before it.
                    Set<BlockPos> hold = new HashSet<>(dry), hers = new HashSet<>(drawn.stream().map(TestSea.Cell::at).toList());
                    BlockPos plate = drawn.stream().map(TestSea.Cell::at).filter(p -> !hold.contains(p) && Direction.Plane.HORIZONTAL.stream()
                            .anyMatch(d -> hold.contains(p.relative(d)) && !hers.contains(p.relative(d.getOpposite())) && hold.contains(p.relative(d).below())
                                    && level.getBlockState(p.relative(d.getOpposite())).is(Blocks.WATER))).findFirst().orElseThrow();
                    level.destroyBlock(plate, false);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    long wet = dry.stream().filter(p -> !level.getFluidState(p).isEmpty()).count();
                    LOG.info("With a hole in her side {} of {} dry cells have water ten seconds after", wet, dry.size());
                    h.assertTrue(wet > 20 && wet < dry.size() / 4, "with a hole in her side " + wet + " of " + dry.size() + " cells have water");
                    chunks.forEach(c -> level.setChunkForced(c.x, c.z, false));
                })
                .thenSucceed();
    }

    /** Water moves there: before that nothing that stays as it was says anything. */
    private static void ticking(GameTestHelper h, ServerLevel level, BoundingBox box) {
        for (BlockPos p : BlockPos.betweenClosed(box.minX() >> 4, 0, box.minZ() >> 4, box.maxX() >> 4, 0, box.maxZ() >> 4)) {
            h.assertTrue(level.isPositionEntityTicking(new BlockPos(p.getX() << 4, box.minY(), p.getZ() << 4)), "her chunks do not tick yet");
        }
    }

    /** Whatever is drawn dry is dry, and what is drawn wet is water to the brim. */
    private static void asDrawn(GameTestHelper h, ServerLevel level, List<TestSea.Cell> drawn, String when) {
        List<String> wrong = new ArrayList<>();
        for (TestSea.Cell c : drawn) {
            boolean wet = c.state().getFluidState().isSource(), is = level.getFluidState(c.at()).isSource(), any = !level.getFluidState(c.at()).isEmpty();
            if (wet != is || !wet && any) wrong.add(c.state() + " is " + level.getBlockState(c.at()) + " at " + c.at().toShortString());
        }
        h.assertTrue(wrong.isEmpty(), when + " " + wrong.size() + " of " + drawn.size() + " cells are not as drawn: " + wrong.stream().limit(5).toList());
    }

    /** Every block of what is there, and the water round it, is told that something changed beside it. */
    private static void stir(ServerLevel level, BoundingBox box) {
        for (BlockPos p : BlockPos.betweenClosed(box.minX() - 1, box.minY() - 1, box.minZ() - 1, box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1)) {
            BlockState there = level.getBlockState(p);
            level.updateNeighborsAt(p, there.getBlock());
            there.updateNeighbourShapes(level, p, Block.UPDATE_ALL);
            if (!there.getFluidState().isEmpty()) level.scheduleTick(p, Fluids.WATER, 1);
        }
    }

    /** The first chunk {@code grid} picks near the middle of the level where that structure stands. */
    private static Optional<ChunkPos> first(ServerLevel level, Structure structure, RandomSpreadStructurePlacement grid) {
        for (int ring = 0; ring < 60; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z += Math.abs(x) == ring ? 1 : Math.max(1, 2 * ring)) {
                    ChunkPos at = grid.getPotentialStructureChunk(level.getSeed(), x * grid.spacing(), z * grid.spacing());
                    if (start(level, structure, at).isValid()) return Optional.of(at);
                }
            }
        }
        return Optional.empty();
    }

    private static StructureStart start(ServerLevel level, Structure structure, ChunkPos at) {
        var land = level.getChunkSource().getGenerator();
        return structure.generate(level.registryAccess(), land, land.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), at, 0, LevelHeightAccessor.create(-64, 384),
                structure.biomes()::contains);
    }

    /** Oyster rafts of the small set in the ordinary world: in the shallow seas, with water under them and the sky over them, and nothing of them dry that should be wet. */
    @GameTest(template = EMPTY, batch = "sea_raft", timeoutTicks = 1200)
    public static void raftsFloatOnTheOrdinarySea(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        SeaStructure raft = structure(h, "oyster_raft");
        Holder<StructureSet> set = registries.registryOrThrow(Registries.STRUCTURE_SET).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, ApocFacility.id("sea_small")));
        RandomSpreadStructurePlacement grid = (RandomSpreadStructurePlacement) set.value().placement();
        ServerLevel level = TestSea.level(h.getLevel().getServer(), "rafts", set);
        ChunkPos at = null;
        for (int ring = 0; ring < 80 && at == null; ring++) {
            for (int x = -ring; x <= ring && at == null; x++) {
                for (int z = -ring; z <= ring && at == null; z += Math.abs(x) == ring ? 1 : Math.max(1, 2 * ring)) {
                    ChunkPos there = grid.getPotentialStructureChunk(level.getSeed(), x * grid.spacing(), z * grid.spacing());
                    if (grid.applyAdditionalChunkRestrictions(there.x, there.z, level.getSeed()) && start(level, raft, there).isValid()) at = there;
                }
            }
        }
        h.assertTrue(at != null, "no raft anywhere near");
        List<ChunkPos> chunks = ChunkPos.rangeClosed(at, 3).toList();
        TestSea.make(level, chunks);
        StructureStart start = level.getChunk(at.x, at.z).getStartForStructure(raft);
        h.assertTrue(start != null && start.isValid(), "the game did not put a raft at " + at);
        BoundingBox box = TestSea.box(start);
        LOG.info("A raft at {}, turned {}", box.getCenter().toShortString(), turned(start));
        h.assertTrue(level.getBiome(box.getCenter()).is(BiomeTags.IS_OCEAN), "it lies in " + level.getBiome(box.getCenter()));
        h.assertTrue(LevelGroundStructure.groundFloor(start.getPieces()) == TestSea.LEVEL - 1, "its level is at " + LevelGroundStructure.groundFloor(start.getPieces()));
        List<TestSea.Cell> drawn = TestSea.drawn(level, start);
        h.startSequence().thenIdle(60).thenExecute(() -> {
            asDrawn(h, level, drawn, "three seconds after");
            for (int x = box.minX() - 8; x <= box.maxX() + 8; x += 7) {
                for (int z = box.minZ() - 8; z <= box.maxZ() + 8; z += 7) {
                    BlockPos p = new BlockPos(x, TestSea.LEVEL - 1, z);
                    if (box.isInside(p)) continue;
                    h.assertTrue(level.getBlockState(p).is(Blocks.WATER) && level.getBlockState(p.above()).isAir() && level.getBlockState(p.below(6)).getFluidState().isSource(), "there is no sea beside it at " + p + ": " + level.getBlockState(p));
                }
            }
            chunks.forEach(c -> level.setChunkForced(c.x, c.z, false));
        }).thenSucceed();
    }

    /**
     * The long hull where the ordinary world's own frozen sea has a place for her, made by the game with all that grows there after her:
     * every block of her is as drawn, but that the hole in the ice has a skin of it. Icebergs of the game's small sort begin at
     * some distance from her, or they would grow into her rooms.
     */
    @GameTest(template = EMPTY, batch = "sea_long_hull", timeoutTicks = 2400)
    public static void aHullLiesInTheFrozenSea(GameTestHelper h) {
        SeaStructure hull = structure(h, "gametest/long_hull");
        Holder<Structure> holder = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, ApocFacility.id("gametest/long_hull")));
        RandomSpreadStructurePlacement grid = new RandomSpreadStructurePlacement(20, 14, RandomSpreadType.LINEAR, 5);
        ServerLevel level = TestSea.level(h.getLevel().getServer(), "hulls", Holder.direct(new StructureSet(holder, grid)));
        ChunkPos at = first(level, hull, grid).orElseThrow(() -> new AssertionError("no hull anywhere near"));
        BoundingBox box = TestSea.box(start(level, hull, at));
        List<ChunkPos> chunks = ChunkPos.rangeClosed(at, 9).filter(c -> box.inflatedBy(14).intersects(c.getMinBlockX(), c.getMinBlockZ(), c.getMaxBlockX(), c.getMaxBlockZ())).toList();
        TestSea.make(level, chunks);
        StructureStart start = level.getChunk(at.x, at.z).getStartForStructure(hull);
        h.assertTrue(start != null && start.isValid() && TestSea.box(start).equals(box), "the game did not put her at " + at);
        List<String> wrong = new ArrayList<>();
        int skins = 0, cells = 0;
        for (TestSea.Cell c : TestSea.drawn(level, start)) {
            cells++;
            BlockState there = level.getBlockState(c.at());
            if (c.state().is(Blocks.WATER) && there.is(Blocks.ICE)) skins++;
            else if (there != c.state()) wrong.add(c.state() + " is " + there + " at " + c.at().toShortString());
        }
        LOG.info("A hull 150 long at {}, turned {}: {} cells, {} not as drawn, {} of the hole's nine frozen over", box.getCenter().toShortString(), turned(start), cells, wrong.size(), skins);
        h.assertTrue(wrong.isEmpty(), wrong.size() + " of " + cells + " cells are not as drawn: " + wrong.stream().limit(5).toList());
        // One begins where there is no ship, and not beside her.
        ChunkPos far = new ChunkPos(at.x + 40, at.z);
        TestSea.make(level, List.of(far));
        BlockStateConfiguration packed = new BlockStateConfiguration(Blocks.PACKED_ICE.defaultBlockState());
        var generator = level.getChunkSource().getGenerator();
        h.assertTrue(Feature.ICEBERG.place(packed, level, generator, level.getRandom(), far.getMiddleBlockPosition(TestSea.LEVEL)), "no iceberg grows where there is no ship");
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos beside = box.getCenter().relative(d, (d.getAxis() == Direction.Axis.X ? box.getXSpan() : box.getZSpan()) / 2 + 9).atY(TestSea.LEVEL);
            h.assertTrue(!Feature.ICEBERG.place(packed, level, generator, level.getRandom(), beside), "an iceberg grows into her from " + beside);
        }
        chunks.forEach(c -> level.setChunkForced(c.x, c.z, false));
        level.setChunkForced(far.x, far.z, false);
        h.succeed();
    }

    /** Icebergs are where they are foretold ({@link SeaStructure#iceberg}), as high as that says, and nowhere else: compared with chunks the game made. */
    @GameTest(template = EMPTY, batch = "sea_icebergs", timeoutTicks = 1200)
    public static void icebergsAreForetold(GameTestHelper h) {
        ServerLevel level = TestSea.level(h.getLevel().getServer(), "bergs");
        RandomState noise = level.getChunkSource().randomState();
        Biome frozen = level.registryAccess().registryOrThrow(Registries.BIOME).get(Biomes.FROZEN_OCEAN);
        // A chunk all of that biome with a berg in it and water beside it.
        ChunkPos at = null;
        for (int ring = 0; ring < 400 && at == null; ring++) {
            for (int x = -ring; x <= ring && at == null; x++) {
                for (int z = -ring; z <= ring && at == null; z += Math.abs(x) == ring ? 1 : Math.max(1, 2 * ring)) {
                    ChunkPos c = new ChunkPos(8 * x, 8 * z);
                    if (all(level, c, Biomes.FROZEN_OCEAN) && bergs(noise, frozen, c) > 60 && bergs(noise, frozen, c) < 200) at = c;
                }
            }
        }
        h.assertTrue(at != null, "no frozen sea near");
        TestSea.make(level, List.of(at));
        int right = 0, high = 0;
        for (int x = at.getMinBlockX(); x <= at.getMaxBlockX(); x++) {
            for (int z = at.getMinBlockZ(); z <= at.getMaxBlockZ(); z++) {
                int foretold = SeaStructure.iceberg(noise, frozen, x, z);
                // The game leaves out one block in a hundred over water: any will do.
                int stands = 0;
                for (int y = TestSea.LEVEL; y < TestSea.LEVEL + 45; y++) if (level.getBlockState(new BlockPos(x, y, z)).is(BlockTags.ICE) || level.getBlockState(new BlockPos(x, y, z)).is(Blocks.SNOW_BLOCK)) stands = y - TestSea.LEVEL + 1;
                if (foretold > 0 == stands > 0) right++;
                if (foretold > 3 && Math.abs(foretold - stands) <= 2) high++;
            }
        }
        LOG.info("In the chunk {} an iceberg covers {} columns; {} of 256 as foretold, {} of them as high", at, bergs(noise, frozen, at), right, high);
        // Small ones of the game's own (iceberg_packed, iceberg_blue) may lie in it too.
        h.assertTrue(right >= 240 && high > 30, "of 256 columns " + right + " are as foretold, " + high + " as high");
        level.setChunkForced(at.x, at.z, false);
        h.succeed();
    }

    private static boolean all(ServerLevel level, ChunkPos c, ResourceKey<Biome> biome) {
        for (int x = -4; x <= 20; x += 4) for (int z = -4; z <= 20; z += 4) if (!level.getUncachedNoiseBiome((c.getMinBlockX() + x) >> 2, TestSea.LEVEL >> 2, (c.getMinBlockZ() + z) >> 2).is(biome)) return false;
        return true;
    }

    private static int bergs(RandomState noise, Biome biome, ChunkPos c) {
        int n = 0;
        for (int x = c.getMinBlockX(); x <= c.getMaxBlockX(); x++) for (int z = c.getMinBlockZ(); z <= c.getMaxBlockZ(); z++) if (SeaStructure.iceberg(noise, biome, x, z) > 0) n++;
        return n;
    }

    // ----- And nobody says a word

    /** Who comes upon the rafts is told no name and gets no advancement for it, though it is a place like any other; and it has no mark on the chart. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 200)
    public static void raftsAreNotAnnounced(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Registry<Structure> all = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (Structure structure : all) {
            Holder<Structure> its = all.wrapAsHolder(structure);
            boolean chart = its.is(TagKey.create(Registries.STRUCTURE, ResourceLocation.parse("apoc_ark:unmarked")));
            if (its.is(Sites.UNANNOUNCED)) h.assertTrue(chart, all.getKey(structure) + " is on the chart, name and all");
        }
        SeaStructure raft = structure(h, "oyster_raft");
        TestSea.Shaped sea = sea(h, (x, z) -> 12);
        ChunkPos at = new ChunkPos(FAR / 16, -60);
        StructureStart start = sea.start(raft, at);
        BlockPos middle = TestSea.box(start).getCenter();
        ChunkPos there = new ChunkPos(middle);
        List<Component> told = new ArrayList<>();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "swimmer"), ClientInformation.createDefault()) {
            @Override
            public void displayClientMessage(Component message, boolean overlay) {
                told.add(message);
            }
        };
        player.setPos(Vec3.atBottomCenterOf(middle));
        level.getChunk(at.x, at.z).setStartForStructure(raft, start);
        level.getChunk(there.x, there.z).addReferenceForStructure(raft, at.toLong());
        try {
            h.assertTrue(Sites.at(level, middle).filter(site -> site.kind().equals(ApocFacility.id("oyster_raft"))).isPresent(), "the rafts are no place");
            Sites.look(player);
            h.assertTrue(told.isEmpty(), "he is told " + told);
            h.assertTrue(!player.getAdvancements().getOrStartProgress(level.getServer().getAdvancements().get(FacilityMilestones.SITE)).isDone(), "he has an advancement for it");
            // The same, but called something: a pier's start put there instead.
            Structure pier = all.get(ApocFacility.id("fishing_pier"));
            StructureStart named = new StructureStart(pier, at, 0, new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(start.getPieces()));
            level.getChunk(at.x, at.z).setStartForStructure(raft, StructureStart.INVALID_START);
            level.getChunk(at.x, at.z).setStartForStructure(pier, named);
            level.getChunk(there.x, there.z).addReferenceForStructure(pier, at.toLong());
            Sites.look(player);
            h.assertTrue(told.size() == 1, "at a pier he is told " + told);
        } finally {
            level.getChunk(at.x, at.z).setAllStarts(Map.of());
            level.getChunk(there.x, there.z).setAllReferences(Map.of());
        }
        h.succeed();
    }
}
