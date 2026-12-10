package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.landing.LandingSites;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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

    /** Bedrock is the nether's roof or the world's floor: never a place to set someone down. */
    @GameTest(template = ROOM)
    public static void bedrockIsNot(GameTestHelper h) {
        h.assertFalse(LandingSites.standable(h.getLevel(), column(h, 1, 1, Blocks.BEDROCK)), "bedrock was standable");
        h.succeed();
    }

    /**
     * What one walks into but should not be set down in: two blocks of powder snow over the ground (a pit one cannot climb
     * out of without leather boots), a cobweb, a berry bush, fire. Grass is fine.
     */
    @GameTest(template = ROOM)
    public static void hazardsAtStandingHeightAreNot(GameTestHelper h) {
        BlockPos snow = column(h, 1, 1, Blocks.STONE);
        h.setBlock(new BlockPos(1, 2, 1), Blocks.POWDER_SNOW);
        h.setBlock(new BlockPos(1, 3, 1), Blocks.POWDER_SNOW);
        h.assertFalse(LandingSites.standable(h.getLevel(), snow), "the bottom of a powder snow pit was standable");
        BlockPos web = column(h, 3, 1, Blocks.STONE);
        h.setBlock(new BlockPos(3, 2, 1), Blocks.COBWEB);
        h.assertFalse(LandingSites.standable(h.getLevel(), web), "a cobweb at the feet was standable");
        BlockPos bush = column(h, 5, 1, Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(5, 2, 1), Blocks.SWEET_BERRY_BUSH);
        h.assertFalse(LandingSites.standable(h.getLevel(), bush), "a berry bush at the feet was standable");
        BlockPos fire = column(h, 1, 3, Blocks.STONE);
        h.setBlock(new BlockPos(1, 2, 3), Blocks.FIRE);
        h.assertFalse(LandingSites.standable(h.getLevel(), fire), "fire at the feet was standable");
        BlockPos grass = column(h, 3, 3, Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(3, 2, 3), Blocks.SHORT_GRASS);
        h.assertTrue(LandingSites.standable(h.getLevel(), grass), "short grass at the feet was taken for a hazard");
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

    /**
     * The camp round a column is where apoc-raid's circle settles: the lowest ground, down in a dip, though it is
     * further than the ground beside it (a roof will do); or, with no standing there, the nearest place to it.
     */
    @GameTest(template = ROOM, skyAccess = true)
    public static void theCampIsTheLowestGround(GameTestHelper h) {
        BlockPos column = h.absolutePos(new BlockPos(3, 3, 3));
        Predicate<BlockPos> room = p -> Math.abs(p.getX() - column.getX()) <= 2 && Math.abs(p.getZ() - column.getZ()) <= 2;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(1, 3, 1), new BlockPos(5, 3, 5))) h.setBlock(p, Blocks.STONE);
        Optional<BlockPos> level = LandingSites.camp(h.getLevel(), column, 8, room);
        h.assertTrue(level.equals(Optional.of(column.above())), "on a level roof, the place is not the column itself but " + level);
        BlockPos dip = new BlockPos(1, 2, 5), inTheDip = h.absolutePos(dip).above();
        h.setBlock(dip.above(), Blocks.AIR);
        h.setBlock(dip, Blocks.STONE);
        Optional<BlockPos> low = LandingSites.camp(h.getLevel(), column, 8, room);
        h.assertTrue(low.equals(Optional.of(inTheDip)), "the place is not the dip at " + inTheDip + " but " + low);
        h.setBlock(dip, Blocks.MAGMA_BLOCK);
        Optional<BlockPos> beside = LandingSites.camp(h.getLevel(), column, 8, room);
        h.assertTrue(beside.isPresent() && beside.get().distManhattan(inTheDip) == 2, "with magma in the dip at " + inTheDip + ", the place is not beside it but " + beside);
        h.succeed();
    }
}
