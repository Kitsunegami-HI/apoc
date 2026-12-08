package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.landing.LandingSites;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Where a pod may set someone down ({@link LandingSites}): each test builds a column in its room and asks about its
 * top. Below the room is the flat test world's solid ground.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class LandingSiteTests {
    private static final String ROOM = "gametest/room";

    private LandingSiteTests() {}

    /** Stacks {@code blocks} from y = 1 up at column {@code x, z}, null for air, and clears two blocks above the stack. */
    private static BlockPos column(GameTestHelper h, int x, int z, Block... blocks) {
        for (int i = 0; i < blocks.length; i++) h.setBlock(new BlockPos(x, 1 + i, z), blocks[i] == null ? Blocks.AIR : blocks[i]);
        BlockPos top = new BlockPos(x, blocks.length, z);
        h.setBlock(top.above(), Blocks.AIR);
        h.setBlock(top.above(2), Blocks.AIR);
        return h.absolutePos(top);
    }

    @GameTest(template = ROOM)
    public static void groundIsStandable(GameTestHelper h) {
        h.assertTrue(LandingSites.standable(h.getLevel(), column(h, 1, 1, Blocks.STONE)), "solid ground was refused");
        h.assertTrue(LandingSites.standable(h.getLevel(), column(h, 3, 1, Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.STONE)),
                "a solid pillar was refused");
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void liquidsAreNot(GameTestHelper h) {
        h.assertFalse(LandingSites.standable(h.getLevel(), column(h, 1, 1, Blocks.WATER)), "water was standable");
        h.assertFalse(LandingSites.standable(h.getLevel(), column(h, 3, 1, Blocks.LAVA)), "lava was standable");
        h.assertFalse(LandingSites.standable(h.getLevel(), column(h, 5, 1, Blocks.STONE, Blocks.WATER)), "water over stone was standable");
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void unsafeBlocksAreNot(GameTestHelper h) {
        h.assertFalse(LandingSites.standable(h.getLevel(), column(h, 1, 1, Blocks.MAGMA_BLOCK)), "magma was standable");
        h.succeed();
    }

    /** A roof: two open blocks under the top. One is only a step, as under a slab. */
    @GameTest(template = ROOM)
    public static void roofsAreNot(GameTestHelper h) {
        h.assertFalse(LandingSites.standable(h.getLevel(), column(h, 1, 1, Blocks.STONE, null, null, Blocks.STONE)), "a roof was standable");
        h.assertFalse(LandingSites.standable(h.getLevel(), column(h, 3, 1, Blocks.STONE, null, null, Blocks.GLASS)), "a glass roof was standable");
        h.assertTrue(LandingSites.standable(h.getLevel(), column(h, 5, 1, Blocks.STONE, null, Blocks.STONE)), "one open block below was taken for a roof");
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void noRoomToStandIsNot(GameTestHelper h) {
        BlockPos top = column(h, 1, 1, Blocks.STONE);
        h.setBlock(new BlockPos(1, 3, 1), Blocks.STONE);
        h.assertFalse(LandingSites.standable(h.getLevel(), top), "a top with a block at head height was standable");
        h.setBlock(new BlockPos(1, 3, 1), Blocks.OAK_LEAVES);
        h.assertFalse(LandingSites.standable(h.getLevel(), top), "a top under leaves at head height was standable");
        h.succeed();
    }

    /** In a loaded chunk, a site is the block above a standable top. */
    @GameTest(template = ROOM)
    public static void findsASiteInAChunk(GameTestHelper h) {
        LevelChunk chunk = h.getLevel().getChunkAt(h.absolutePos(BlockPos.ZERO));
        Optional<BlockPos> site = LandingSites.find(chunk, RandomSource.create(1));
        h.assertTrue(site.isPresent(), "no site in a chunk of flat ground");
        h.assertTrue(new ChunkPos(site.get()).equals(chunk.getPos()), "the site is outside the chunk");
        h.assertTrue(LandingSites.standable(h.getLevel(), site.get().below()), "the site is not above a standable top");
        h.succeed();
    }
}
