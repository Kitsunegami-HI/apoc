package dev.apoc.ark.client;

import dev.apoc.ark.landing.LandingArea;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.client.FarTerrain;
import java.util.Arrays;
import net.minecraft.util.Mth;

/** A north-up crop of the very same tiles as the ground below the ship. Shared by all tables in view. */
final class BridgeRelief {
    static final int SIDE = 65;
    private static final int COUNT = SIDE * SIDE;

    final LandingArea area;
    private final FarTerrain.TileSource terrain;
    final float[] height = new float[COUNT];
    final int[] colour = new int[COUNT];
    private final int lod, width;
    private final ShardPos first;
    private final TerrainTile[] survey, estimate;
    private final int[] samples = new int[COUNT];
    private final boolean[] water = new boolean[COUNT];
    private long nextCheck = Long.MIN_VALUE;
    int known;

    BridgeRelief(LandingArea area) {
        this(area, new FarTerrain.Summary(area.surface()));
    }

    BridgeRelief(LandingArea area, FarTerrain.TileSource terrain) {
        this.area = area;
        this.terrain = terrain;
        // Aim for one terrain sample per vertex, keeping the request bounded for large server radii.
        int detail = 0;
        while (detail + 1 < TerrainTile.LEVELS && TerrainTile.step(detail + 1) * (SIDE - 1) <= area.radius() * 2) detail++;
        lod = detail;
        first = ShardPos.ofBlock(area.minX(), area.minZ());
        ShardPos last = ShardPos.ofBlock(area.maxX(), area.maxZ());
        width = last.x() - first.x() + 1;
        survey = new TerrainTile[width * (last.z() - first.z() + 1)];
        estimate = new TerrainTile[survey.length];
        Arrays.fill(height, Float.NaN);
    }

    int coordinate(int minimum, int i) {
        return minimum + Math.round(i * (2f * area.radius()) / (SIDE - 1));
    }

    /** The cache serves immutable tiles. No vertex work until one is replaced or arrives. */
    void refresh(long tick) {
        if (tick < nextCheck && tick >= nextCheck - 10) return;
        nextCheck = tick + 10;
        boolean changed = false;
        for (int i = 0; i < survey.length; i++) {
            ShardPos pos = new ShardPos(first.x() + i % width, first.z() + i / width);
            TerrainTile measured = terrain.tile(pos, lod);
            TerrainTile predicted = measured != null && measured.surveyedChunks() == ShardPos.SIZE_CHUNKS * ShardPos.SIZE_CHUNKS
                    ? null : terrain.estimate(pos, Math.max(lod, 1));
            changed |= measured != survey[i] || predicted != estimate[i];
            survey[i] = measured;
            estimate[i] = predicted;
        }
        if (changed) sample();
    }

    private void sample() {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        known = 0;
        Arrays.fill(height, Float.NaN);
        for (int i = 0; i < COUNT; i++) {
            int x = coordinate(area.minX(), i % SIDE), z = coordinate(area.minZ(), i / SIDE);
            ShardPos pos = ShardPos.ofBlock(x, z);
            int n = (pos.z() - first.z()) * width + pos.x() - first.x();
            int u = x - pos.minBlockX(), v = z - pos.minBlockZ();
            TerrainTile tile = survey[n];
            if (tile == null || !tile.known(u / tile.step(), v / tile.step())) tile = estimate[n];
            if (tile == null || !tile.known(u / tile.step(), v / tile.step())) {
                samples[i] = TerrainTile.UNKNOWN;
                continue;
            }
            int sx = u / tile.step(), sz = v / tile.step();
            int y = tile.height(sx, sz);
            samples[i] = y;
            water[i] = tile.depth(sx, sz) > 0;
            low = Math.min(low, y);
            high = Math.max(high, y);
            known++;
        }
        if (known == 0) return;
        // Blend adjacent canopy samples. A single tall tree should not make a needle over the coast.
        float[] relief = new float[COUNT];
        for (int i = 0; i < COUNT; i++) {
            if (samples[i] == TerrainTile.UNKNOWN) continue;
            if (water[i]) {
                relief[i] = samples[i];
                continue;
            }
            int sum = 0, weight = 0;
            for (int dz = -1; dz <= 1; dz++) {
                int z = i / SIDE + dz;
                if (z < 0 || z >= SIDE) continue;
                for (int dx = -1; dx <= 1; dx++) {
                    int x = i % SIDE + dx;
                    if (x < 0 || x >= SIDE) continue;
                    int y = samples[z * SIDE + x];
                    if (y == TerrainTile.UNKNOWN) continue;
                    int k = (dx == 0 ? 2 : 1) * (dz == 0 ? 2 : 1);
                    sum += y * k;
                    weight += k;
                }
            }
            relief[i] = (float) sum / weight;
        }
        float scale = 1.0f / Math.max(32, high - low);
        for (int i = 0; i < COUNT; i++) {
            int y = samples[i];
            if (y == TerrainTile.UNKNOWN) continue;
            float rise = (relief[i] - low) * scale;
            height[i] = 1.03f + rise * 1.13f;
            // A raking light across the relief and narrow elevation bands, with deeper blue for water.
            float west = i % SIDE > 0 && samples[i - 1] != TerrainTile.UNKNOWN ? relief[i - 1] : relief[i];
            float north = i >= SIDE && samples[i - SIDE] != TerrainTile.UNKNOWN ? relief[i - SIDE] : relief[i];
            float k = Mth.clamp(.26f + .53f * rise + (2 * relief[i] - west - north) * scale * 1.65f
                    + (Math.floorMod(Math.round(relief[i]), 6) == 0 ? .13f : 0), .12f, 1);
            colour[i] = water[i] ? 0x084377 : Mth.color(.025f + .18f * k, .18f + .59f * k, .27f + .51f * k);
        }
    }
}
