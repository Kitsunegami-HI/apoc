package dev.apoc.ark.client;

import dev.apoc.ark.battery.SurfaceCamera;
import dev.apoc.ark.landing.LandingArea;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/** Separate, read-only surface sections. Never insert remote chunks or actors into the ark's ClientLevel. */
final class ScopeWorld implements BlockAndTintGetter, AutoCloseable {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    final LandingArea area;
    final Map<Long, Column> columns = new HashMap<>();

    ScopeWorld(LandingArea area) {
        this.area = area;
    }

    static final class Column {
        final int x, z, bottom;
        final LevelChunkSection[] sections;
        final DataLayer[] sky, block;
        final int[] heights = new int[256];
        ScopeMesh mesh;
        boolean dirty = true;

        Column(SurfaceCamera.Column packet) {
            x = packet.x();
            z = packet.z();
            var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(packet.data()));
            try {
                bottom = buf.readInt();
                int count = buf.readUnsignedByte();
                if (count < 1 || count > SurfaceCamera.MAX_SECTIONS) throw new IllegalArgumentException("invalid scope height");
                sections = new LevelChunkSection[count];
                sky = new DataLayer[count];
                block = new DataLayer[count];
                var biomes = Minecraft.getInstance().level.registryAccess().registryOrThrow(Registries.BIOME);
                for (int i = 0; i < count; i++) {
                    sections[i] = new LevelChunkSection(biomes);
                    sections[i].read(buf);
                    sky[i] = light(buf);
                    block[i] = light(buf);
                }
                for (int i = 0; i < 256; i++) {
                    int h = count * 16;
                    while (h > 0 && !Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(
                            sections[(h - 1) >> 4].getBlockState(i & 15, (h - 1) & 15, i >> 4))) h--;
                    heights[i] = (bottom << 4) + h;
                }
            } finally {
                buf.release();
            }
        }

        private static DataLayer light(FriendlyByteBuf buf) {
            int v = buf.readUnsignedByte();
            if (v < 16) return new DataLayer(v);
            byte[] bytes = new byte[DataLayer.SIZE];
            buf.readBytes(bytes);
            return new DataLayer(bytes);
        }

        int height(int x, int z) {
            return heights[(z & 15) * 16 + (x & 15)];
        }

        void dispose() {
            if (mesh != null) mesh.close();
            mesh = null;
        }
    }

    void accept(SurfaceCamera.Column packet) {
        Column c = new Column(packet);
        Column old = columns.put(ChunkPos.asLong(c.x, c.z), c);
        if (old != null) {
            c.mesh = old.mesh;
            old.mesh = null;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Column neighbour = columns.get(ChunkPos.asLong(c.x + d.getStepX(), c.z + d.getStepZ()));
            if (neighbour != null) neighbour.dirty = true;
        }
    }

    void trim(int cx, int cz) {
        columns.values().removeIf(c -> {
            if (Math.max(Math.abs(c.x - cx), Math.abs(c.z - cz)) <= SurfaceCamera.RADIUS) return false;
            c.dispose();
            return true;
        });
    }

    @Nullable Column at(int x, int z) {
        return columns.get(ChunkPos.asLong(x >> 4, z >> 4));
    }

    @Override public BlockState getBlockState(BlockPos pos) {
        if (!area.contains(pos)) return AIR;
        Column c = at(pos.getX(), pos.getZ());
        if (c == null) return AIR;
        int i = (pos.getY() >> 4) - c.bottom;
        return i < 0 || i >= c.sections.length ? AIR
                : c.sections[i].getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    @Override public int getBrightness(LightLayer type, BlockPos pos) {
        Column c = at(pos.getX(), pos.getZ());
        if (c != null) {
            int i = (pos.getY() >> 4) - c.bottom;
            if (i >= 0 && i < c.sections.length)
                return (type == LightLayer.SKY ? c.sky : c.block)[i].get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
        }
        return type == LightLayer.SKY ? 15 : 0;
    }

    @Override public int getRawBrightness(BlockPos pos, int darken) {
        return Math.max(getBrightness(LightLayer.BLOCK, pos), getBrightness(LightLayer.SKY, pos) - darken);
    }

    @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        Column c = at(pos.getX(), pos.getZ());
        if (c == null) return 0xffffff;
        int i = Math.clamp((pos.getY() >> 4) - c.bottom, 0, c.sections.length - 1);
        var biome = c.sections[i].getNoiseBiome((pos.getX() & 15) >> 2, (pos.getY() & 15) >> 2, (pos.getZ() & 15) >> 2);
        return resolver.getColor(biome.value(), pos.getX(), pos.getZ());
    }

    @Override public float getShade(Direction d, boolean shade) {
        return !shade ? 1 : switch (d) {
            case UP -> 1;
            case DOWN -> .5f;
            case NORTH, SOUTH -> .8f;
            case WEST, EAST -> .6f;
        };
    }

    @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
    @Override public @Nullable BlockEntity getBlockEntity(BlockPos p) { return null; }
    @Override public LevelLightEngine getLightEngine() { return Minecraft.getInstance().level.getLightEngine(); }
    @Override public int getMinBuildHeight() { return -2048; }
    @Override public int getHeight() { return 4096; }

    @Override public void close() {
        columns.values().forEach(Column::dispose);
        columns.clear();
    }
}
