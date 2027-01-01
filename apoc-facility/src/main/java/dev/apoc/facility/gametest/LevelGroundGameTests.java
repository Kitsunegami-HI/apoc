package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.worldgen.CoastalStructure;
import dev.apoc.facility.worldgen.Earthwork;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import dev.apoc.facility.worldgen.SeaStructure;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Where buildings are put ({@link LevelGroundStructure}), on the land of the ordinary world, though none is built; and how
 * the land is made to meet one that says {@code earthwork} ({@link Earthwork}).
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class LevelGroundGameTests {
    /** The seed of an ordinary world with a mega mall in the cell 14, 24 of its structure set, on uneven ground. */
    private static final long MALL_SEED = 20261212L;

    private LevelGroundGameTests() {}

    /** A building that has no land made to meet it is put on dry ground that hardly slopes, or nowhere: both happen. */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void buildingsStandOnLevelGround(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        Structure structure = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id("quarantined_building"));
        h.assertTrue(structure instanceof LevelGroundStructure l && l.earthwork().isEmpty(), "a quarantined building does not look for level ground");
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 7);
        int stand = 0, none = 0;
        // Where the world has any of it: from 1024 blocks out.
        for (int x = 80; x <= 140; x += 20) {
            for (int z = -30; z <= 30; z += 20) {
                StructureStart start = structure.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), 7, new ChunkPos(x, z), 0,
                        heights, biome -> true);
                if (!start.isValid()) {
                    none++;
                    continue;
                }
                stand++;
                BoundingBox box = start.getPieces().getFirst().getBoundingBox();
                h.assertTrue(Math.abs(box.minX() - x * 16) <= 64 && Math.abs(box.minZ() - z * 16) <= 64, "it went too far off: " + box);
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                for (int bx : new int[] {box.minX(), box.maxX()}) {
                    for (int bz : new int[] {box.minZ(), box.maxZ()}) {
                        int top = land.getBaseHeight(bx, bz, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
                        low = Math.min(low, top);
                        high = Math.max(high, top);
                        h.assertTrue(land.getBaseHeight(bx, bz, Heightmap.Types.OCEAN_FLOOR_WG, heights, random) == top, "it stands in water: " + box);
                    }
                }
                h.assertTrue(high - low <= 9, "the ground under it goes from " + low + " to " + high + ": " + box);
            }
        }
        h.assertTrue(stand > 0 && none > 0, stand + " stand, and there is no place for " + none);
        h.succeed();
    }

    /**
     * The greatest buildings, those of tiers 3 and 4, begin 1024 and 2560 blocks from 0,0, where regions are of tier 2 and 3;
     * all others are everywhere. Nearer than that there is none of them, whatever the ground; further out there is.
     */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void theGreatOnesStandFurtherOut(GameTestHelper h) {
        Map<Integer, Set<String>> from = Map.of(1024, Set.of("quarantined_building", "prepper_bunker", "military_base", "cargo_wharf"),
                2560, Set.of("bunker", "general_hospital", "bio_lab", "mega_mall", "container_port", "chemical_plant", "icebreaker"));
        RegistryAccess registries = h.getLevel().registryAccess();
        registries.registryOrThrow(Registries.STRUCTURE).entrySet().stream().filter(e -> e.getKey().location().getNamespace().equals(ApocFacility.MODID)).forEach(e -> {
            String name = e.getKey().location().getPath().replace("_desert", "");
            int beyond = switch (e.getValue()) {
                case LevelGroundStructure s -> s.beyond();
                case CoastalStructure s -> s.beyond();
                case SeaStructure s -> s.beyond();
                default -> 0;
            };
            int due = from.entrySet().stream().filter(f -> f.getValue().contains(name)).mapToInt(Map.Entry::getKey).findFirst().orElse(0);
            h.assertTrue(name.startsWith("gametest") || beyond == due, name + " begins at " + beyond + ", not at " + due);
        });
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 7);
        Structure building = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id("quarantined_building"));
        int near = 0, far = 0;
        for (int x = -90; x <= 90; x += 15) {
            for (int z = -90; z <= 90; z += 15) {
                ChunkPos at = new ChunkPos(x, z);
                boolean stands = building.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), 7, at, 0,
                        LevelHeightAccessor.create(-64, 384), biome -> true).isValid();
                if (Math.hypot(at.getMiddleBlockX(), at.getMiddleBlockZ()) < 1024) near += stands ? 1 : 0;
                else far += stands ? 1 : 0;
            }
        }
        h.assertTrue(near == 0 && far > 0, near + " stand near 0,0 and " + far + " further out");
        h.succeed();
    }

    /** Where a strongpoint would stand, one chunk of it is town land: it stands beside the town, or nowhere. With no land but the town's there is none at all. */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void buildingsKeepOutOfTowns(GameTestHelper h) {
        keepsOff(h, "strongpoint", 7, strongpoints(), "a town", StandInTowns::with, StructureStart::getBoundingBox);
    }

    /** The same where that chunk has a highway, but that vanilla may fit the land there to a building that makes none meet it. */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void buildingsKeepOffHighways(GameTestHelper h) {
        keepsOff(h, "quarantined_building", 7, strongpoints().stream().map(c -> new ChunkPos(c.x + 110, c.z)).toList(), "a highway", StandInTowns::withRoad,
                start -> BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow());
    }

    /**
     * The small ones have the land made to meet them too: a strongpoint stands on ground up to 10 blocks uneven, a little of
     * it under water, its floor midway between the lowest and the highest and its lowest layer in the ground, as on level ground.
     */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void aSmallOneStandsMidwayToo(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 7);
        LevelGroundStructure strongpoint = (LevelGroundStructure) registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id("strongpoint"));
        int steep = 0, stand = 0;
        for (ChunkPos at : strongpoints()) {
            StructureStart start = strongpoint.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), 7, at, 0, heights, biome -> true);
            if (!start.isValid()) continue;
            stand++;
            BoundingBox box = start.getPieces().getFirst().getBoundingBox();
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            List<int[]> columns = new ArrayList<>();
            for (int x : new int[] {box.minX(), box.maxX()}) for (int z : new int[] {box.minZ(), box.maxZ()}) columns.add(new int[] {x, z});
            for (int x = box.minX() + 8; x < box.maxX(); x += 8) for (int z = box.minZ() + 8; z < box.maxZ(); z += 8) columns.add(new int[] {x, z});
            for (int[] c : columns) {
                int top = land.getBaseHeight(c[0], c[1], Heightmap.Types.WORLD_SURFACE_WG, heights, random);
                low = Math.min(low, top);
                high = Math.max(high, top);
            }
            if (high - low > 6) steep++;
            int floor = LevelGroundStructure.groundFloor(start.getPieces());
            h.assertTrue(high - low <= 10 && floor + 1 == Math.floorDiv(low + high, 2) - 1, "its lowest layer is at " + floor + ", the ground goes from " + (low - 1) + " to " + (high - 1));
        }
        h.assertTrue(stand > 0 && steep > 0, stand + " stand, " + steep + " of them on steep ground");
        h.succeed();
    }

    /** A mall keeps off them with its bank too: under a highway's deck the land is not shaped, and the bank would end there in a drop or a wall of earth. */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void aMallsBankKeepsOffHighways(GameTestHelper h) {
        keepsOff(h, "mega_mall", MALL_SEED, List.of(mall(h)), "a highway", StandInTowns::withRoad, StructureStart::getBoundingBox);
    }

    /** The chunks a strongpoint is tried in. */
    private static List<ChunkPos> strongpoints() {
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = -30; x <= 30; x += 20) {
            for (int z = -30; z <= 30; z += 20) chunks.add(new ChunkPos(x, z));
        }
        return chunks;
    }

    /** The chunk the structure set picks for the mall of {@link #MALL_SEED}. */
    private static ChunkPos mall(GameTestHelper h) {
        return cell(h, "mega_mall", 14, 24);
    }

    private static ChunkPos cell(GameTestHelper h, String building, int cellX, int cellZ) {
        RegistryAccess registries = h.getLevel().registryAccess();
        LevelGroundStructure mall = (LevelGroundStructure) registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(building));
        RandomSpreadStructurePlacement grid = (RandomSpreadStructurePlacement) registries.registryOrThrow(Registries.STRUCTURE_SET)
                .get(mall.room().orElseThrow().set()).placement();
        return grid.getPotentialStructureChunk(MALL_SEED, cellX * grid.spacing(), cellZ * grid.spacing());
    }

    /**
     * @param places the chunks {@code building} is tried in, in the ordinary world of {@code seed}
     * @param all    what is to be kept off: the building, or that and the land made to meet it
     */
    private static void keepsOff(GameTestHelper h, String building, long seed, List<ChunkPos> places, String what, StandInTowns.Taking taking, Function<StructureStart, BoundingBox> all) {
        RegistryAccess registries = h.getLevel().registryAccess();
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        Structure structure = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(building));
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), seed);
        Function<ChunkPos, StructureStart> site = at -> structure.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), seed, at, 0, heights, biome -> true);
        int stand = 0;
        for (ChunkPos at : places) {
            StructureStart start = site.apply(at);
            if (!start.isValid()) continue;
            stand++;
            BoundingBox box = all.apply(start);
            ChunkPos taken = new ChunkPos(box.maxX() >> 4, box.minZ() >> 4), beside = new ChunkPos(taken.x + 1, taken.z);
            taking.with(land, taken::equals, () -> {
                StructureStart moved = site.apply(at);
                h.assertTrue(!moved.isValid() || !all.apply(moved).intersects(taken.getMinBlockX(), taken.getMinBlockZ(), taken.getMaxBlockX(), taken.getMaxBlockZ()),
                        "it stands on " + what + " at " + taken + ": " + (moved.isValid() ? all.apply(moved) : ""));
            });
            taking.with(land, beside::equals, () -> {
                StructureStart same = site.apply(at);
                h.assertTrue(same.isValid() && all.apply(same).equals(box), "with " + what + " beside it at " + beside + " it does not stand at " + box);
            });
            taking.with(land, c -> true, () -> h.assertTrue(!site.apply(at).isValid(), "with nothing round it but " + what + " it stands at " + at));
        }
        h.assertTrue(stand > 0, "none stands, with or without " + what);
        h.succeed();
    }

    /**
     * A mega mall in the ordinary world ({@link #MALL_SEED}) stands on ground 27 blocks
     * uneven and partly over water, with its ground floor midway between the lowest and the highest ground under it, and no
     * more of it over water than its {@code earthwork} lets it, none of that higher than its ground floor.
     */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void aMallStandsMidwayOnUnevenGround(GameTestHelper h) {
        standsMidway(h, "mega_mall", 14, 24, 20);
    }

    /** {@code building}, in the cell of its set that is {@code cellX}, {@code cellZ} from the middle of the world, where the ground is at least {@code uneven} blocks uneven. */
    static void standsMidway(GameTestHelper h, String building, int cellX, int cellZ, int uneven) {
        RegistryAccess registries = h.getLevel().registryAccess();
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), MALL_SEED);
        LevelGroundStructure mall = (LevelGroundStructure) registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(building));
        ChunkPos at = cell(h, building, cellX, cellZ);
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        StructureStart start = mall.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), MALL_SEED, at, 0, heights,
                mall.biomes()::contains);
        h.assertTrue(start.isValid(), "no " + building + " stands at " + at);
        BoundingBox box = BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, looks = 0, wet = 0, water = Integer.MIN_VALUE;
        List<int[]> columns = new ArrayList<>();
        for (int x : new int[] {box.minX(), box.maxX()}) {
            for (int z : new int[] {box.minZ(), box.maxZ()}) columns.add(new int[] {x, z});
        }
        for (int x = box.minX() + 8; x < box.maxX(); x += 8) {
            for (int z = box.minZ() + 8; z < box.maxZ(); z += 8) columns.add(new int[] {x, z});
        }
        for (int[] c : columns) {
            int top = land.getBaseHeight(c[0], c[1], Heightmap.Types.WORLD_SURFACE_WG, heights, random);
            low = Math.min(low, top);
            high = Math.max(high, top);
            looks++;
            if (land.getBaseHeight(c[0], c[1], Heightmap.Types.OCEAN_FLOOR_WG, heights, random) < top) {
                wet++;
                water = Math.max(water, top);
            }
        }
        int floor = LevelGroundStructure.groundFloor(start.getPieces());
        h.assertTrue(high - low >= uneven && high - low <= mall.maxSlope(), "the ground under it goes from " + low + " to " + high);
        h.assertTrue(floor == Math.floorDiv(low + high, 2) - 1, "its ground floor is at " + floor + ", the ground goes from " + (low - 1) + " to " + (high - 1));
        h.assertTrue(wet > 0 && wet <= mall.earthwork().orElseThrow().water() * looks, wet + " of " + looks + " looks at its ground were at water");
        h.assertTrue(water - 1 <= floor, "water at " + (water - 1) + ", over its ground floor at " + floor);
        h.succeed();
    }

    /**
     * Round a building that says {@code earthwork} ({@link Earthwork}): a building 12 by 10 whose ground floor is at 14 stands
     * with its west half over land at 4, two blocks of air under it, and its east half in land at 22. The gap is filled;
     * the land {@code d} blocks out is banked up or cut back to no more than {@code d} from 14, of grass over dirt; a tree on
     * the cut goes with it; water, and a brick wall on the land, are left as they are. Under the open sky: a ceiling of
     * barriers over it would be something built on every column, and nothing would be touched.
     */
    @GameTest(template = "gametest/empty_48", batch = "sites", skyAccess = true)
    public static void theLandIsMadeToMeetABuilding(GameTestHelper h) {
        meets(h, Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.DIRT);
    }

    /** The same in the land as it is after the end of the world: a building sits in that, not in the game's own earth. */
    @GameTest(template = "gametest/empty_48", batch = "sites", skyAccess = true)
    public static void aBankIsOfTheTownsTurfAndSoil(GameTestHelper h) {
        meets(h, TownBlocks.TOWN_TURF.get(), TownBlocks.TOWN_SOIL.get(), TownBlocks.TOWN_SOIL.get());
    }

    @GameTest(template = "gametest/empty_48", batch = "sites", skyAccess = true)
    public static void aBankIsOfDriedMud(GameTestHelper h) {
        meets(h, Blocks.PACKED_MUD, TownBlocks.TOWN_SOIL.get(), TownBlocks.TOWN_SOIL.get());
    }

    @GameTest(template = "gametest/empty_48", batch = "sites", skyAccess = true)
    public static void aBankIsOfAsh(GameTestHelper h) {
        meets(h, Blocks.GRAVEL, Blocks.TUFF, Blocks.TUFF);
    }

    /** {@link #theLandIsMadeToMeetABuilding} in land of {@code turf} over {@code earth}, banked up of {@code turf} over {@code bed}. */
    private static void meets(GameTestHelper h, Block turf, Block earth, Block bed) {
        ServerLevel level = h.getLevel();
        int ground = 14, bank = 12, low = 4, high = 22;
        BoundingBox building = new BoundingBox(18, ground - 7, 19, 29, ground + 5, 28);
        BlockPos water = new BlockPos(building.minX() - 4, low, 23), wall = new BlockPos(building.maxX() + 3, high, 21), tree = new BlockPos(building.maxX() + 5, high, 25);
        List<BlockPos> limbs = List.of(new BlockPos(building.minX() - 3, low + 9, 21), new BlockPos(building.maxX() + 2, high + 6, 26));
        for (int x = 1; x < 47; x++) {
            for (int z = 1; z < 47; z++) {
                int top = x < 24 ? low : high;
                for (int y = 1; y <= top; y++) h.setBlock(new BlockPos(x, y, z), y == top ? turf : earth);
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(building.minX(), building.minY(), building.minZ(), building.maxX(), building.maxY(), building.maxZ())) {
            h.setBlock(p, Blocks.STONE);
        }
        for (int y = building.minY() - 1; y > low; y--) {
            for (int x = building.minX(); x < 24; x++) {
                for (int z = building.minZ(); z <= building.maxZ(); z++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        h.setBlock(water, Blocks.WATER);
        for (int y = 1; y <= 4; y++) h.setBlock(wall.above(y), Blocks.BRICKS);
        for (int y = 1; y <= 4; y++) h.setBlock(tree.above(y), Blocks.OAK_LOG);
        // Limbs of trees further off, over the low side and the high.
        for (BlockPos limb : limbs) h.setBlock(limb, LandBlocks.BARE_BRANCH.get());

        BlockPos origin = h.absolutePos(BlockPos.ZERO);
        Earthwork.shape(level, building.moved(origin.getX(), origin.getY(), origin.getZ()), origin.getY() + ground, bank,
                new BoundingBox(1, 0, 1, 46, 31, 46).moved(origin.getX(), origin.getY(), origin.getZ()));

        for (int x = building.minX(); x < 24; x++) {
            for (int z = building.minZ(); z <= building.maxZ(); z++) {
                for (int y = low + 1; y < building.minY(); y++) h.assertTrue(level.getBlockState(h.absolutePos(new BlockPos(x, y, z))).isSolid(), "a gap under the building at " + x + " " + y + " " + z);
            }
        }
        h.assertBlockPresent(Blocks.WATER, water);
        for (int y = 1; y <= 4; y++) h.assertBlockPresent(Blocks.BRICKS, wall.above(y));
        h.assertBlockPresent(turf, wall);
        int banked = 0, cut = 0;
        for (int x = 1; x < 47; x++) {
            for (int z = 1; z < 47; z++) {
                int dx = Math.max(0, Math.max(building.minX() - x, x - building.maxX())), dz = Math.max(0, Math.max(building.minZ() - z, z - building.maxZ()));
                double out = Math.sqrt(dx * dx + dz * dz);
                if (dx == 0 && dz == 0 || out > bank || x == water.getX() && z == water.getZ() || x == wall.getX() && z == wall.getZ()) continue;
                int top = 31;
                while (level.getBlockState(h.absolutePos(new BlockPos(x, top, z))).isAir() || limbs.contains(new BlockPos(x, top, z))) top--;
                int was = x < 24 ? low : high;
                h.assertTrue(Math.abs(top - ground) <= (int) out, "the land at " + x + " " + z + ", " + (int) out + " out, is at " + top);
                h.assertTrue(top == was || Math.abs(was - ground) > (int) out, "the land at " + x + " " + z + " was moved from " + was + " to " + top);
                h.assertBlockPresent(turf, new BlockPos(x, top, z));
                if (top > was) {
                    banked++;
                    if (top - was > 1) h.assertBlockPresent(bed, new BlockPos(x, top - 1, z));
                }
                if (top < was) cut++;
            }
        }
        h.assertTrue(banked > 100 && cut > 100, banked + " columns banked up, " + cut + " cut back");
        h.succeed();
    }
}
