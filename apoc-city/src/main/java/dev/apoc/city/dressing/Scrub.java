package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Trees gone wild on the banks round a town: a short trunk that leans once, and a crown of two lumps.
 *
 * @param leaves the crowns there are, each of one kind
 * @param chance how likely it is that there is a thicket, in each square of {@code patch} blocks
 * @param fill   how much of the ground in the middle of one has a tree
 */
public record Scrub(BlockState trunk, List<BlockState> leaves, float chance, int patch, float fill) {
    static final Codec<Scrub> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.fieldOf("trunk").forGetter(Scrub::trunk),
            ExtraCodecs.nonEmptyList(BlockState.CODEC.listOf()).fieldOf("leaves").forGetter(Scrub::leaves),
            Codec.floatRange(0, 1).fieldOf("chance").forGetter(Scrub::chance),
            Codec.intRange(1, 32).fieldOf("patch").forGetter(Scrub::patch),
            Codec.floatRange(0, 1).fieldOf("fill").forGetter(Scrub::fill)
    ).apply(i, Scrub::new));

    /** How far it spreads from its foot, in blocks. */
    static final int REACH = 4;

    /** Whether one grows on that ground; only in the chunk's own columns, so that none comes twice. */
    boolean here(WorldGenLevel level, BlockPos ground, ChunkPos chunk) {
        if (!new ChunkPos(ground).equals(chunk)) return false;
        float thick = Patches.across(level.getSeed() ^ patch, ground.getX(), ground.getZ(), patch, chance);
        return thick > 0 && Patches.roll(Patches.dice(level.getSeed(), ground.getX(), 40, ground.getZ()), 0) < fill * thick;
    }

    /** {@code white}: of what its crown is instead, in the snow. */
    void grow(WorldGenLevel level, BlockPos foot, Optional<BlockState> white) {
        long dice = Patches.dice(level.getSeed(), foot.getX(), 41, foot.getZ());
        int high = 3 + (int) (4 * Patches.roll(dice, 0)), big = high > 4 ? 2 : 1, dx = (int) (3 * Patches.roll(dice, 1)) - 1, dz = (int) (3 * Patches.roll(dice, 2)) - 1;
        for (int y = 0; y < high; y++) if (!Growth.free(level, foot.above(y)) && !level.getBlockState(foot.above(y)).canBeReplaced()) return;
        BlockState leaf = white.orElse(leaves.get((int) (leaves.size() * Patches.roll(dice, 3))));
        BlockPos top = foot.above(high - 1);
        lump(level, top.above(), big, leaf, dice);
        lump(level, top.offset(2 * dx, -1, 2 * dz), 1, leaf, dice >>> 7);
        for (int y = 0; y < high; y++) level.setBlock(foot.above(y), trunk, Block.UPDATE_CLIENTS);
    }

    private static void lump(WorldGenLevel level, BlockPos middle, int r, BlockState leaf, long dice) {
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-r - 1, -r, -r - 1), middle.offset(r + 1, r, r + 1))) {
            double away = Math.sqrt(at.distToCenterSqr(middle.getX() + 0.5, middle.getY() + 0.5, middle.getZ() + 0.5));
            if (away <= r + 0.9 - 0.8 * Patches.roll(Patches.dice(dice, at.getX(), at.getY(), at.getZ()), 0) && Growth.free(level, at)) level.setBlock(at, leaf, Block.UPDATE_CLIENTS);
        }
    }
}
