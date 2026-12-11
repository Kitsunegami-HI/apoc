package dev.apoc.fx.client.view;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.fx.ApocFx;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What one sees through but a thermal imager does not: water, and the blocks in {@link #BLOCKS}. The depth copied before
 * translucent terrain has neither, so they are looked for along lines from the eye to what is warm, and those found
 * drawn with it, to hide it.
 */
final class Heatproof {
    static final TagKey<Block> BLOCKS = TagKey.create(Registries.BLOCK, ApocFx.id("heatproof"));
    /** Blocks in all; and how many of them a line goes through. */
    private static final int MOST = 256, DEEP = 2;
    /** Blocks between two lines where they end, and the share of the way there that they are at least apart. */
    private static final double APART = 0.9, APART_FAR = 0.04;

    private final LongSet found = new LongOpenHashSet();
    private int passed;

    void clear() {
        found.clear();
    }

    /** Looks between the eye and something, whose feet are {@code at} from there. */
    void find(ClientLevel level, Vec3 eye, Vec3 at, Entity entity) {
        double wide = entity.getBbWidth() * 0.7 + 0.1, high = entity.getBbHeight() / 2 + 0.1;
        Vec3 middle = at.add(0, entity.getBbHeight() / 2, 0);
        double flat = middle.horizontalDistance(), apart = Math.max(APART, middle.length() * APART_FAR);
        double sideX = flat < 1e-3 ? 1 : -middle.z / flat, sideZ = flat < 1e-3 ? 0 : middle.x / flat;
        int across = Mth.clamp(Mth.ceil(2 * wide / apart), 1, 6), up = Mth.clamp(Mth.ceil(2 * high / apart), 1, 8);
        for (int i = 0; i <= across && found.size() < MOST; i++) {
            double side = Mth.lerp((double) i / across, -wide, wide);
            for (int j = 0; j <= up; j++) {
                passed = 0;
                Vec3 to = eye.add(middle.x + sideX * side, middle.y + Mth.lerp((double) j / up, -high, high), middle.z + sideZ * side);
                BlockGetter.traverseBlocks(eye, to, level, this::look, l -> null);
            }
        }
    }

    /** Not null where a line may as well end. */
    private @Nullable Boolean look(ClientLevel level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        if (state.isAir()) return null;
        if (state.is(BLOCKS) || state.getFluidState().is(FluidTags.WATER)) {
            found.add(at.asLong());
            return ++passed >= DEEP ? Boolean.TRUE : null;
        }
        return state.isSolidRender(level, at) ? Boolean.TRUE : null;
    }

    /** All that was found. */
    void draw(ClientLevel level, Vec3 eye, VertexConsumer into) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (LongIterator i = found.iterator(); i.hasNext(); ) {
            at.set(i.nextLong());
            BlockState state = level.getBlockState(at);
            if (state.is(BLOCKS)) boxes(state.getShape(level, at), eye, at, into);
            FluidState fluid = state.getFluidState();
            if (fluid.is(FluidTags.WATER)) boxes(fluid.getShape(level, at), eye, at, into);
        }
    }

    private static void boxes(VoxelShape shape, Vec3 eye, BlockPos at, VertexConsumer into) {
        double dx = at.getX() - eye.x, dy = at.getY() - eye.y, dz = at.getZ() - eye.z;
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> box(into, (float) (x0 + dx), (float) (y0 + dy), (float) (z0 + dz),
                (float) (x1 + dx), (float) (y1 + dy), (float) (z1 + dz)));
    }

    private static void box(VertexConsumer into, float x0, float y0, float z0, float x1, float y1, float z1) {
        for (int end = 0; end < 2; end++) {
            float x = end == 0 ? x0 : x1, y = end == 0 ? y0 : y1, z = end == 0 ? z0 : z1;
            corner(into, x, y0, z0);
            corner(into, x, y1, z0);
            corner(into, x, y1, z1);
            corner(into, x, y0, z1);
            corner(into, x0, y, z0);
            corner(into, x1, y, z0);
            corner(into, x1, y, z1);
            corner(into, x0, y, z1);
            corner(into, x0, y0, z);
            corner(into, x1, y0, z);
            corner(into, x1, y1, z);
            corner(into, x0, y1, z);
        }
    }

    private static void corner(VertexConsumer into, float x, float y, float z) {
        into.addVertex(x, y, z).setColor(255, 255, 255, 255).setUv(0, 0).setNormal(0, 1, 0);
    }
}
