package dev.apoc.ark.client.tram;

import dev.apoc.ark.tram.Tram;
import dev.apoc.ark.tram.TramShape;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The light a tram throws on what is round it: before her lamp on the track, and out of her windows. A few blocks of air by
 * her are the game's own light blocks for as long as she is there: in this client's picture of the world only, the server
 * knows nothing of them. They go along with her, a few times a second at most.
 */
final class TramGlow {
    /** Where from, in her space, and how bright. */
    private record Lamp(Vec3 at, int bright) {}

    private static final Lamp[] LAMPS = {
            new Lamp(new Vec3(0, 1.5, TramShape.LONG + 1.6), 15), new Lamp(new Vec3(0, 1.5, TramShape.LONG + 7), 12), new Lamp(new Vec3(0, 1.5, TramShape.LONG + 13), 8),
            new Lamp(new Vec3(TramShape.HALF + 0.6, 2.6, 4.6), 11), new Lamp(new Vec3(TramShape.HALF + 0.6, 2.6, -4.6), 11), new Lamp(new Vec3(-TramShape.HALF - 0.6, 2.6, 4.6), 11), new Lamp(new Vec3(-TramShape.HALF - 0.6, 2.6, -4.6), 11)};
    /** How far she goes before they follow, in blocks; how near the eye has to be. */
    private static final double FOLLOWS = 2, NEAR = 96;

    private final Map<BlockPos, BlockState> lit = new HashMap<>();
    private Vec3 from;

    /** Each tick of hers; {@code shines}: whether her lamps are on and she is there to be seen. */
    void tick(Tram tram, boolean shines) {
        Level level = tram.level();
        // By the eye, not by a player: whoever only watches sees it too.
        if (!shines || Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(tram.position()) > NEAR * NEAR) {
            out(level);
            return;
        }
        if (from != null && from.distanceToSqr(tram.position()) < FOLLOWS * FOLLOWS && (tram.pace() > 0 || from.equals(tram.position()))) return;
        from = tram.position();
        Map<BlockPos, Integer> want = new HashMap<>();
        for (Lamp lamp : LAMPS) want.merge(BlockPos.containing(tram.pose().out(lamp.at)), lamp.bright, Math::max);
        lit.entrySet().removeIf(e -> {
            if (want.containsKey(e.getKey())) return false;
            back(level, e.getKey(), e.getValue());
            return true;
        });
        want.forEach((pos, bright) -> {
            BlockState there = level.getBlockState(pos), shining = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, bright);
            if (there.equals(shining) || !there.isAir() && !lit.containsKey(pos)) return;
            lit.putIfAbsent(pos.immutable(), there);
            level.setBlock(pos, shining, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        });
    }

    /** All of it goes out. */
    void out(Level level) {
        lit.forEach((pos, was) -> back(level, pos, was));
        lit.clear();
        from = null;
    }

    private static void back(Level level, BlockPos pos, BlockState was) {
        // Unless the server has put something else there since.
        if (level.getBlockState(pos).is(Blocks.LIGHT)) level.setBlock(pos, was, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
