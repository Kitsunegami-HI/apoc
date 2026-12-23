package dev.apoc.land.gametest;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Trees;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The trees of every look of the land, grown one after another in the same place ({@link Trees}). */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class TreeGameTests {
    private static final int EACH = 24, WIDE = 10, HIGH = 26;
    private static final BlockPos FOOT = new BlockPos(24, 2, 24);

    private TreeGameTests() {}

    /** What {@code stand} grows of {@code dice}, by where it is from its foot; what was there before is cleared. */
    private static Map<BlockPos, BlockState> grown(GameTestHelper h, Look.Stand stand, long dice) {
        ServerLevel level = h.getLevel();
        BlockPos foot = h.absolutePos(FOOT);
        int still = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        BlockPos.betweenClosed(foot.offset(-WIDE, 0, -WIDE), foot.offset(WIDE, HIGH, WIDE)).forEach(at -> level.setBlock(at, Blocks.AIR.defaultBlockState(), still));
        BlockPos.betweenClosed(foot.offset(-WIDE, -1, -WIDE), foot.offset(WIDE, -1, WIDE)).forEach(at -> level.setBlock(at, Blocks.STONE.defaultBlockState(), still));
        Trees.grow(level, foot, stand, dice);
        Map<BlockPos, BlockState> all = new HashMap<>();
        BlockPos.betweenClosed(foot.offset(-WIDE, 0, -WIDE), foot.offset(WIDE, HIGH, WIDE)).forEach(at -> {
            if (!level.isEmptyBlock(at)) all.put(at.subtract(foot).immutable(), level.getBlockState(at));
        });
        return all;
    }

    /** However the dice fall all wood of a tree holds together, side to side; each block of it knows its neighbours, and a dead one's limbs go no further than said. The same dice make the same tree. */
    @GameTest(templateNamespace = "apoc_facility", template = "gametest/empty_48", timeoutTicks = 400)
    public static void everyTreeIsOfOnePiece(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Set<Look.Stand> stands = new HashSet<>();
        level.registryAccess().registryOrThrow(Look.KEY).forEach(look -> stands.addAll(look.trees()));
        h.assertTrue(stands.size() > 10, "only " + stands.size() + " sorts of trees");
        int branches = 0;
        for (Look.Stand stand : stands) for (long dice = 1; dice <= EACH; dice++) {
            long own = dice * 0x9E3779B97F4A7C15L;
            Map<BlockPos, BlockState> tree = grown(h, stand, own);
            String which = stand.shape() + " of " + stand.trunk().getBlock() + ", dice " + dice;
            Set<BlockPos> wood = new HashSet<>();
            Block branch = stand.branch().orElse(stand.trunk()).getBlock();
            tree.forEach((at, state) -> {
                if (state.is(stand.trunk().getBlock()) || state.is(branch)) wood.add(at);
            });
            h.assertTrue(wood.contains(BlockPos.ZERO), which + " has no foot");
            Set<BlockPos> held = new HashSet<>(Set.of(BlockPos.ZERO));
            Deque<BlockPos> open = new ArrayDeque<>(held);
            while (!open.isEmpty()) {
                BlockPos at = open.remove();
                for (Direction side : Direction.values()) if (wood.contains(at.relative(side)) && held.add(at.relative(side))) open.add(at.relative(side));
            }
            h.assertTrue(held.equals(wood), which + ": " + (wood.size() - held.size()) + " blocks of its wood hang in the air");
            BlockPos foot = h.absolutePos(FOOT);
            for (BlockPos at : wood) {
                BlockState state = tree.get(at);
                h.assertValueEqual(state, Block.updateFromNeighbourShapes(state, level, foot.offset(at)), which + " at " + at);
                if (state.is(branch) && !state.is(stand.trunk().getBlock())) branches++;
                if (stand.shape() == Look.Shape.DEAD) h.assertTrue(Math.max(Math.abs(at.getX()), Math.abs(at.getZ())) <= Trees.REACH, which + " reaches to " + at);
            }
            if (dice <= 3) h.assertTrue(tree.equals(grown(h, stand, own)), which + " is another tree the second time");
        }
        h.assertTrue(branches > 1000, "only " + branches + " branches in all");
        h.succeed();
    }
}
