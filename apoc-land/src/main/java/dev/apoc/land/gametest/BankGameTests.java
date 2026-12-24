package dev.apoc.land.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Trees;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.TrackPiece;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** What slid down against the steps of the land ({@code look/Banks}), in chunks made as the world is. */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class BankGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    /** Half the side, in chunks, of what is looked at. */
    private static final int LOOK = 3;
    private static final TagKey<Block> NATURAL = TagKey.create(Registries.BLOCK, ApocLand.id("natural"));

    private BankGameTests() {}

    /** Each bank there is with the ground it is for, over all looks. */
    static Map<Block, Set<Block>> banks(ServerLevel level) {
        Map<Block, Set<Block>> all = new HashMap<>();
        level.registryAccess().registryOrThrow(Look.KEY).forEach(look -> look.ground().banks().forEach((ground, bank) -> all.computeIfAbsent(bank, b -> new HashSet<>()).add(ground)));
        return all;
    }

    /** Heights of the land in a finished world, kept as they are asked for often. */
    private record Land(ServerLevel level, Map<Long, Integer> known) {
        Land(ServerLevel level) {
            this(level, new HashMap<>());
        }

        /** The highest block of the ground: under trees, plants and water. */
        int top(int x, int z) {
            return known.computeIfAbsent(ChunkPos.asLong(x, z), k -> {
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z);
                while (level.getBlockState(at).is(Trees.TREES) || !level.getBlockState(at).blocksMotion()) at.move(Direction.DOWN);
                return at.getY();
            });
        }

        BlockState at(int x, int y, int z) {
            return level.getBlockState(new BlockPos(x, y, z));
        }

        boolean wet(int x, int z) {
            return !level.getFluidState(new BlockPos(x, top(x, z) + 1, z)).isEmpty();
        }
    }

    /** The boxes of what is built on the land in those chunks; the ways to it are part of the land. */
    private static List<BoundingBox> built(ServerLevel level, List<ChunkPos> chunks) {
        List<BoundingBox> all = new ArrayList<>();
        for (ChunkPos c : chunks) {
            ChunkAccess chunk = level.getChunk(c.x, c.z);
            chunk.getAllReferences().forEach((structure, from) -> {
                if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) return;
                for (long start : from) {
                    StructureStart its = level.getChunk(ChunkPos.getX(start), ChunkPos.getZ(start), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
                    if (its != null) its.getPieces().stream().filter(p -> !(p instanceof TrackPiece)).map(StructurePiece::getBoundingBox).filter(b -> !all.contains(b)).forEach(all::add);
                }
            });
        }
        return all;
    }

    /** What is wrong with the banks in those chunks, whose neighbours are made too; and in {@code count} how many there are and how many steps have none though one could lie there. */
    private static void look(ServerLevel level, List<ChunkPos> chunks, List<String> wrong, Map<String, Integer> count) {
        Map<Block, Set<Block>> banks = banks(level);
        List<BoundingBox> built = built(level, chunks);
        count.merge("buildings", built.size(), Integer::sum);
        Land land = new Land(level);
        List<String> bare = new ArrayList<>();
        for (ChunkPos c : chunks) for (int x = c.getMinBlockX(); x <= c.getMaxBlockX(); x++) for (int z = c.getMinBlockZ(); z <= c.getMaxBlockZ(); z++) {
            int y = land.top(x, z);
            BlockState bank = land.at(x, y + 1, z), ground = land.at(x, y, z);
            boolean[] high = new boolean[4];
            boolean step = false, odd = false, cliff = false;
            for (int i = 0; i < 4; i++) for (int k = 0; k < 4; k++) high[i] |= land.top(x - 1 + i % 2 + k % 2, z - 1 + i / 2 + k / 2) == y + 1;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int beside = land.top(x + dx, z + dz);
                BlockState its = land.at(x + dx, beside, z + dz);
                odd |= land.wet(x + dx, z + dz) || !its.is(NATURAL) || !its.isCollisionShapeFullBlock(level, new BlockPos(x + dx, beside, z + dz));
                cliff |= Math.abs(dx) + Math.abs(dz) == 1 && beside < y - 2;
                step |= Math.abs(dx) + Math.abs(dz) == 1 && beside == y + 1;
            }
            BlockPos at = new BlockPos(x, y + 1, z);
            if (banks.containsKey(bank.getBlock())) {
                count.merge("banks", 1, Integer::sum);
                String its = bank + " at " + at.toShortString();
                if (!banks.get(bank.getBlock()).contains(ground.getBlock())) wrong.add(its + " lies on " + ground);
                if (odd) wrong.add(its + " lies by water or something that is no ground");
                if (cliff) wrong.add(its + " lies at the brink of a cliff");
                if (built.stream().anyMatch(b -> b.isInside(at))) wrong.add(its + " lies in a building");
                // North-west, north-east, south-west, south-east.
                boolean pit = high[0] && high[3] || high[1] && high[2];
                for (int i = 0; i < 4; i++) {
                    boolean its_ = high(bank, i % 2, i / 2);
                    if (its_ && !high[i]) wrong.add(its + " leans on nothing one higher in its corner " + i);
                    if (!its_ && high[i] && !pit) wrong.add(its + " leaves a step open in its corner " + i);
                }
            } else if (step && !odd && !cliff && bank.isAir() && banks.values().stream().anyMatch(b -> b.contains(ground.getBlock())) && built.stream().noneMatch(b -> b.inflatedBy(1).isInside(at))) {
                bare.add(at.toShortString() + " on " + ground);
            }
        }
        count.put("bare", bare.size());
        // Some have none: there the game has put a lump of dirt into the rock, or a lake of lava beside it, once they lay.
        if (bare.size() * 100 > count.getOrDefault("banks", 0)) wrong.add("no bank lies before the steps at " + bare);
    }

    /** Whether a bank is high in its corner in the west ({@code x} 0) or east, north ({@code z} 0) or south, as it is drawn. */
    private static boolean high(BlockState bank, int x, int z) {
        Direction down = bank.getValue(BlockStateProperties.HORIZONTAL_FACING), behind = down.getOpposite(), right = down.getClockWise();
        boolean back = 2 * x - 1 == behind.getStepX() || 2 * z - 1 == behind.getStepZ(), aside = 2 * x - 1 == right.getStepX() || 2 * z - 1 == right.getStepZ();
        return switch (bank.getValues().entrySet().stream().filter(e -> e.getKey().getName().equals("shape")).findFirst().orElseThrow().getValue().toString().toLowerCase(Locale.ROOT)) {
            case "straight" -> back;
            case "inner" -> back || aside;
            default -> back && aside;
        };
    }

    /** In every look a bank lies before each step of one, on ground of its own kind, high where the land beside it is one higher and nowhere else; none in a building, by the water, at the brink of a cliff. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void everyBankLeansOnAStep(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<String> wrong = new ArrayList<>();
        int buildings = 0;
        for (String name : List.of("wild_grass", "mist_wood", "cedar_hills", "dead_wood", "cracked_flats", "ash_waste")) {
            ChunkPos middle = TestLand.nearest(level, TestLand.look(level, name).biomes()::contains, 48).orElseThrow();
            ChunkPos.rangeClosed(middle, LOOK + 1).forEach(c -> level.getChunk(c.x, c.z));
            Map<String, Integer> count = new TreeMap<>();
            int before = wrong.size();
            look(level, ChunkPos.rangeClosed(middle, LOOK).toList(), wrong, count);
            LOG.info("{}: in {} chunks {}, {} wrong", name, (2 * LOOK + 1) * (2 * LOOK + 1), count, wrong.size() - before);
            if (count.getOrDefault("banks", 0) < 200) wrong.add("there are only " + count + " banks in " + name);
            buildings += count.get("buildings");
        }
        if (buildings == 0) wrong.add("no building stands anywhere near");
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** Round a place of the wild, whose land is cut and banked to meet it, as anywhere; and none in it. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theLandRoundAPlaceHasBanks(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        List<String> wrong = new ArrayList<>();
        for (ResourceLocation id : List.of(TestPlaces.SLOPE, TestPlaces.OWN, TestPlaces.WALLED)) {
            Plan.Placed placed = Plan.of(level).nearest(id, BlockPos.ZERO, 12000).orElseThrow();
            BoundingBox box = placed.box().inflatedBy(12);
            List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).toList();
            chunks.stream().flatMap(c -> ChunkPos.rangeClosed(c, 1)).distinct().forEach(c -> level.getChunk(c.x, c.z));
            Map<String, Integer> count = new TreeMap<>();
            int before = wrong.size();
            look(level, chunks, wrong, count);
            LOG.info("{}: in {} chunks round it {}, {} wrong", id, chunks.size(), count, wrong.size() - before);
            if (count.getOrDefault("banks", 0) < 50) wrong.add("there are only " + count + " banks round " + id);
        }
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** None in a town or on the columns beside it, which that may still raise or lower; further off as anywhere. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void noBankLiesBesideATown(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.TOWNS);
        ChunkPos middle = TestLand.nearest(level, TestLand.look(level, "ash_waste").biomes()::contains, 48).orElseThrow();
        StandInTowns.land = c -> c.equals(middle);
        try {
            ChunkPos.rangeClosed(middle, 2).forEach(c -> level.getChunk(c.x, c.z));
        } finally {
            StandInTowns.land = c -> false;
        }
        Set<Block> banks = banks(level).keySet();
        int near = 0, far = 0;
        BoundingBox town = new BoundingBox(middle.getMinBlockX() - 1, 0, middle.getMinBlockZ() - 1, middle.getMaxBlockX() + 1, 0, middle.getMaxBlockZ() + 1);
        for (BlockPos p : BlockPos.betweenClosed(town.minX() - 12, 0, town.minZ() - 12, town.maxX() + 12, 0, town.maxZ() + 12)) {
            if (!banks.contains(level.getBlockState(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p)).getBlock())) continue;
            if (town.intersects(p.getX(), p.getZ(), p.getX(), p.getZ())) near++;
            else far++;
        }
        h.assertTrue(near == 0 && far > 50, near + " banks lie in the town or beside it, " + far + " further off");
        h.succeed();
    }
}
