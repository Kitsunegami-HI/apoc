package dev.apoc.mobs.crow;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Where a crow sits on a thing whose shape does not say: a wire has none, a pole's says nothing of its arms. {@code
 * data/<namespace>/apoc_mobs/crow_foothold/}.
 *
 * @param block   the block; a file for one that is not there is left alone
 * @param feet    where the feet are, in sixteenths as the model is drawn (its front to the north), beyond the block too. One
 *                list for every block; or several, for a thing drawn over so many blocks along its z, taken by the block's
 *                place in the world, as apoc-fx's {@code every} does
 * @param along   the way that runs which it holds on to, as drawn
 * @param mirrored seen from behind it is the same: it is turned to its axis, not to its front
 */
public record Footholds(ResourceLocation block, List<List<Vec3>> feet, Optional<Direction.Axis> along, boolean mirrored) {
    public static final Codec<Footholds> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("block").forGetter(Footholds::block),
            Vec3.CODEC.listOf(1, 64).listOf(1, 64).fieldOf("feet").forGetter(Footholds::feet),
            Direction.Axis.CODEC.optionalFieldOf("along").forGetter(Footholds::along),
            Codec.BOOL.optionalFieldOf("mirrored", false).forGetter(Footholds::mirrored)
    ).apply(i, Footholds::new));

    private static volatile Map<Block, Footholds> of = Map.of();

    static final CodecJsonLoader<Footholds> LOADER = new CodecJsonLoader<>("apoc_mobs/crow_foothold", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Footholds> entries) {
            Map<Block, Footholds> found = new HashMap<>();
            entries.values().forEach(f -> BuiltInRegistries.BLOCK.getOptional(f.block).ifPresent(b -> found.put(b, f)));
            of = Map.copyOf(found);
        }
    };

    static boolean has(BlockState state) {
        return of.containsKey(state.getBlock());
    }

    /** The perches {@code state} at {@code pos} has by its file; none if it has no file. */
    static void of(BlockPos pos, BlockState state, Consumer<Perch> out) {
        Footholds it = of.get(state.getBlock());
        if (it == null) return;
        int turn = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? it.turn(state.getValue(BlockStateProperties.HORIZONTAL_FACING)) : 0;
        boolean across = turn % 2 == 1;
        List<Vec3> feet = it.feet.get(Math.floorMod(across ? pos.getX() : pos.getZ(), it.feet.size()));
        Direction.Axis along = it.along.map(a -> !across || a == Direction.Axis.Y ? a : a == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X).orElse(null);
        BlockPos block = pos.immutable();
        for (Vec3 f : feet) {
            double x = f.x / 16, z = f.z / 16;
            for (int t = 0; t < turn; t++) {
                double was = x;
                x = 1 - z;
                z = was;
            }
            out.accept(new Perch(block, new Vec3(pos.getX() + x, pos.getY() + f.y / 16, pos.getZ() + z), along, true));
        }
    }

    /** How many quarters clockwise the model stands turned. A mirrored one's blockstate knows two: as drawn, and three quarters. */
    private int turn(Direction facing) {
        if (mirrored) return facing.getAxis() == Direction.Axis.X ? 3 : 0;
        return (facing.get2DDataValue() + 2) % 4;
    }
}
