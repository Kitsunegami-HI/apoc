package dev.apoc.land.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.Track;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What becomes of a place of the wild once the world runs, and what the dice of its templates leave in it. */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class PlaceStateGameTests {
    private static final String EMPTY = "gametest/empty";

    private PlaceStateGameTests() {}

    /** The game's own, without the tests'. */
    private static List<ResourceLocation> places(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Place.KEY).keySet().stream().filter(id -> !id.getPath().startsWith("gametest/")).sorted().toList();
    }

    /** Four thousand blocks round, no place of the game's stands where no way leads to it. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aWayLeadsToEveryPlace(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<String> wrong = new ArrayList<>();
        Map<String, List<Integer>> all = new TreeMap<>();
        for (Place.Size size : Place.Size.values()) for (int x = -4096 / size.cell; x < 4096 / size.cell; x++) for (int z = -4096 / size.cell; z < 4096 / size.cell; z++) Plan.of(level).in(size, x, z).ifPresent(placed -> {
            if (placed.place().lead().isEmpty()) return;
            int longest = placed.ways().stream().mapToInt(Track.Walked::length).max().orElse(0);
            all.computeIfAbsent(placed.id().getPath(), k -> new ArrayList<>()).add(longest);
            if (longest < 16) wrong.add(placed.id() + " at " + placed.box().getCenter().toShortString() + " has ways of " + placed.ways().stream().map(Track.Walked::length).toList());
        });
        all.forEach((id, ways) -> LogUtils.getLogger().info("{}: {} places, the longest way of {} is 32 blocks or more", id, ways.size(), ways.stream().filter(w -> w >= 32).count()));
        h.assertTrue(!all.isEmpty() && wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong));
        h.succeed();
    }

    /** Ten seconds after somebody has stirred it, the water of each place is where it was: none has run out over the land, and none of its springs is gone. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void waterStaysInItsBed(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<BoundingBox> boxes = new ArrayList<>();
        List<ChunkPos> held = new ArrayList<>();
        Map<BlockPos, FluidState> was = new HashMap<>();
        int wet = 0;
        for (ResourceLocation id : places(level)) {
            Plan.Placed placed = Plan.of(level).nearest(id, BlockPos.ZERO, 12000).orElseThrow();
            // The plan's box says only where, not how high. Deeper down the caves have water of their own.
            BoundingBox box = new BoundingBox(placed.box().minX(), placed.site().y() - 6, placed.box().minZ(), placed.box().maxX(), placed.site().y() + 32, placed.box().maxZ());
            boxes.add(box);
            ChunkPos.rangeClosed(new ChunkPos(box.minX() - 16 >> 4, box.minZ() - 16 >> 4), new ChunkPos(box.maxX() + 16 >> 4, box.maxZ() + 16 >> 4)).forEach(held::add);
        }
        held.forEach(c -> level.setChunkForced(c.x, c.z, true));
        for (BoundingBox box : boxes) for (BlockPos p : around(box)) {
            FluidState there = level.getFluidState(p);
            if (there.isEmpty()) continue;
            was.put(p.immutable(), there);
            if (!box.isInside(p)) continue;
            wet++;
            level.scheduleTick(p.immutable(), there.getType(), 1);
        }
        int all = wet;
        h.runAfterDelay(200, () -> {
            List<String> wrong = new ArrayList<>();
            for (BoundingBox box : boxes) for (BlockPos p : around(box)) {
                FluidState there = level.getFluidState(p), before = was.get(p);
                if (before == null && !there.isEmpty()) wrong.add("water has run to " + p.toShortString());
                if (before != null && before.isSource() && !there.isSource()) wrong.add("a spring has gone at " + p.toShortString());
            }
            held.forEach(c -> level.setChunkForced(c.x, c.z, false));
            LogUtils.getLogger().info("{} blocks of water in {} places stirred", all, boxes.size());
            h.assertTrue(all > 0 && wrong.isEmpty(), wrong.size() + " of " + all + ": " + String.join("; ", wrong.stream().limit(12).toList()));
            h.succeed();
        });
    }

    private static Iterable<BlockPos> around(BoundingBox box) {
        return BlockPos.betweenClosed(box.minX() - 12, box.minY(), box.minZ() - 12, box.maxX() + 12, box.maxY(), box.maxZ() + 12);
    }

    /** One candle in four burns, where a rule goes with the template; in the templates themselves none does. */
    @GameTest(template = EMPTY)
    public static void oneCandleInFourBurns(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        int lit = 0, all = 0;
        for (ResourceLocation id : places(level)) for (Place.Part part : level.registryAccess().registryOrThrow(Place.KEY).get(id).parts()) for (Place.Template its : part.templates()) {
            StructureTemplate template = level.getStructureManager().get(its.id()).orElseThrow();
            List<StructureTemplate.StructureBlockInfo> candles = template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.CANDLE, false);
            h.assertTrue(candles.stream().noneMatch(c -> lit(c.state())), "a candle burns in " + its.id() + " itself");
            if (its.processors().isEmpty()) continue;
            StructurePlaceSettings settings = new StructurePlaceSettings();
            its.processors().ifPresent(list -> list.value().list().forEach(settings::addProcessor));
            for (int i = 0; i < 200 && !candles.isEmpty(); i++) {
                BlockPos at = new BlockPos(37 * i, 0, 91 * i);
                for (StructureTemplate.StructureBlockInfo info : StructureTemplate.processBlockInfos(level, at, at, settings, candles, template)) {
                    if (!info.state().is(Blocks.CANDLE)) continue;
                    all++;
                    if (lit(info.state())) lit++;
                }
            }
        }
        LogUtils.getLogger().info("{} of {} candles burn", lit, all);
        h.assertTrue(all > 400 && Math.abs(lit / (double) all - 0.25) < 0.07, lit + " of " + all + " candles burn");
        h.succeed();
    }

    private static boolean lit(BlockState candle) {
        return candle.getOptionalValue(BlockStateProperties.LIT).orElse(false);
    }
}
