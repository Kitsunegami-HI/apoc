package dev.apoc.land.look;

import dev.apoc.land.ApocLand;
import dev.apoc.lib.service.TownQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** What stands, grows and lies on a chunk's land, once all is built there: trees first, then the rest where they left room. */
public final class CoverFeature extends Feature<NoneFeatureConfiguration> {
    /** The ground it may be on. */
    static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, ApocLand.id("ground"));

    public CoverFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ChunkPos chunk = new ChunkPos(context.origin());
        if (TownQuery.get().isTown(level.getLevel(), chunk)) return false;
        Look.Here here = new Look.Here(level);
        long seed = level.getSeed();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            Look look = ground(level, here, at, x, z);
            if (look == null) continue;
            for (int i = 0; i < look.trees().size(); i++) {
                Look.Stand stand = look.trees().get(i);
                if (!stands(seed + 211 * i, stand, x, z)) continue;
                Trees.grow(level, at.immutable(), stand, Patches.dice(seed + i, x, 41, z));
                break;
            }
        }
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            Look look = ground(level, here, at, x, z);
            if (look == null || !level.getBlockState(at).isAir()) continue;
            for (int i = 0; i < look.cover().size(); i++) {
                Look.Cover cover = look.cover().get(i);
                if (cover.on().isPresent() && !level.getBlockState(at.below()).is(cover.on().get())) continue;
                long dice = Patches.dice(seed + 307 * i, x, 17, z);
                float thick = cover.chance() > 0 ? Math.max(0, Patches.across(seed + 401 + i, x, z, cover.patch(), cover.chance())) : 0;
                if (Patches.roll(dice, 0) >= Math.max(cover.rest(), cover.fill() * Math.min(1, 1.6f * thick))) continue;
                Growth.pick(cover.things(), Patches.roll(dice, 1)).place(level, at.immutable(), dice >>> 24);
                break;
            }
        }
        return true;
    }

    /** Puts {@code at} on the open ground of a column and says what the land is there; null if there is none of ours. */
    private static Look ground(WorldGenLevel level, Look.Here here, BlockPos.MutableBlockPos at, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (!level.getBlockState(at.set(x, y - 1, z)).is(GROUND)) return null;
        at.set(x, y, z);
        return here.at(x, y - 1, z);
    }

    /** Whether one of them stands in that very place: one place in each square of {@code every} blocks, not too near its edge. */
    private static boolean stands(long seed, Look.Stand stand, int x, int z) {
        int every = stand.every(), i = Math.floorDiv(x, every), k = Math.floorDiv(z, every), room = Math.max(1, every - 1);
        long dice = Patches.dice(seed, i, 23, k);
        if (x - i * every != (int) (room * Patches.roll(dice, 0)) || z - k * every != (int) (room * Patches.roll(dice, 1))) return false;
        float wood = Math.clamp((Patches.waves(seed + 5, x, z, stand.wide()) - 0.3f) / 0.4f, 0f, 1f);
        return Patches.roll(dice, 2) < stand.rest() + (stand.chance() - stand.rest()) * wood;
    }
}
