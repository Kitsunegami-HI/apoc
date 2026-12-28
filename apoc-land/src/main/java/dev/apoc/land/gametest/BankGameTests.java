package dev.apoc.land.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Trees;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The banks of the rivers that run through our land. */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class BankGameTests {
    private BankGameTests() {}

    /** On a river's dry banks lies the ground of the land it runs through and none of the game's grass and dirt; and it is the same whichever chunk is first. */
    @GameTest(template = "gametest/empty", timeoutTicks = 6000)
    public static void banksAreOfTheLandBesideThem(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE), other = TestLand.level(h.getLevel().getServer(), TestLand.OTHER);
        List<Look> looks = Look.lands(level.registryAccess().registryOrThrow(Look.KEY)).toList();
        List<String> wrong = new ArrayList<>();
        int seen = 0, rivers = 0;
        // Rivers with a land of ours on both sides, some way apart.
        for (int ring = 1; ring < 60 && rivers < 4; ring++) for (int i = -ring; i <= ring && rivers < 4; i++) {
            ChunkPos at = new ChunkPos(ring * 7, i * 7);
            if (!river(level, at.getMiddleBlockX(), at.getMiddleBlockZ()) || !ours(level, looks, at.getMiddleBlockX() - 40, at.getMiddleBlockZ()) || !ours(level, looks, at.getMiddleBlockX() + 40, at.getMiddleBlockZ())
                    || !ours(level, looks, at.getMiddleBlockX(), at.getMiddleBlockZ() - 40) && !ours(level, looks, at.getMiddleBlockX(), at.getMiddleBlockZ() + 40)) continue;
            rivers++;
            List<ChunkPos> chunks = ChunkPos.rangeClosed(at, 2).toList();
            chunks.forEach(c -> level.getChunk(c.x, c.z));
            chunks.reversed().forEach(c -> other.getChunk(c.x, c.z));
            for (ChunkPos c : ChunkPos.rangeClosed(at, 1).toList()) for (int x = c.getMinBlockX(); x <= c.getMaxBlockX(); x++) for (int z = c.getMinBlockZ(); z <= c.getMaxBlockZ(); z++) {
                BlockPos top = new BlockPos(x, ground(level, x, z), z);
                if (!level.getFluidState(top.above()).isEmpty() || !river(level, x, z)) continue;
                seen++;
                BlockState on = level.getBlockState(top);
                if (on.is(Blocks.GRASS_BLOCK) || on.is(Blocks.DIRT) && level.getBlockState(top.below()).is(Blocks.DIRT)) wrong.add(on.getBlock() + " at " + top.toShortString());
                if (!lump(on) && !lump(other.getBlockState(top)) && on != other.getBlockState(top)) wrong.add(on + " or " + other.getBlockState(top) + " at " + top.toShortString());
            }
        }
        LogUtils.getLogger().info("{} columns of bank at {} rivers", seen, rivers);
        h.assertTrue(rivers > 1 && seen > 60 && wrong.isEmpty(), rivers + " rivers, " + seen + " columns, " + wrong.size() + " wrong: " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** What the game strews over the border of a chunk, before or after the next one's ground is laid. */
    private static boolean lump(BlockState state) {
        return state.is(Blocks.DIRT) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY);
    }

    /** The highest block of the land there, under trees and what lies on it. */
    private static int ground(ServerLevel level, int x, int z) {
        int y = GroundFeature.top(level, x, z);
        while (level.getBlockState(new BlockPos(x, y, z)).is(Trees.TREES) || !level.getBlockState(new BlockPos(x, y, z)).blocksMotion()) y--;
        return y;
    }

    private static boolean river(ServerLevel level, int x, int z) {
        return TestLand.biome(level, x, z).is(BiomeTags.IS_RIVER);
    }

    private static boolean ours(ServerLevel level, List<Look> looks, int x, int z) {
        Holder<Biome> biome = TestLand.biome(level, x, z);
        return looks.stream().anyMatch(l -> l.biomes().contains(biome));
    }
}
