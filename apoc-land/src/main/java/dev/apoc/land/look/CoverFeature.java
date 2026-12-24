package dev.apoc.land.look;

import dev.apoc.land.ApocLand;
import dev.apoc.lib.service.TownQuery;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * What stands, grows and lies on a chunk's land, once all is built there: what is wider than a column first ({@link Strewn}), then the trees, then the rest where they left room.
 * Buildings bring the game's grass and sand with them, for their yards and the land they are cut out of, and the game has
 * put lumps of dirt where rock shows: that becomes the land's own first. No tree comes near a building ({@link Built}), and in its yard nothing grows on what was laid there.
 */
public final class CoverFeature extends Feature<NoneFeatureConfiguration> {
    /** The ground it may be on. */
    public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, ApocLand.id("ground"));
    /** What stands so close that one sees nothing behind it, though it is one block high. */
    private static final TagKey<Block> BUSHES = TagKey.create(Registries.BLOCK, ApocLand.id("bushes"));
    /** The game's own ground as it is on top, which a building may have brought. */
    private static final TagKey<Block> TOPS = TagKey.create(Registries.BLOCK, ApocLand.id("tops"));
    /** How far a lump of dirt that the game puts into the rock of one chunk may reach into the next, in blocks. */
    private static final int LUMP = 6;

    public CoverFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ChunkPos chunk = new ChunkPos(context.origin());
        if (TownQuery.get().isTown(level.getLevel(), chunk)) return false;
        Look.Here looks = new Look.Here(level);
        long seed = level.getSeed();
        Built built = new Built(level, chunk);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        LongSet lumps = new LongOpenHashSet();
        for (int x = chunk.getMinBlockX() - LUMP; x <= chunk.getMaxBlockX() + LUMP; x++) for (int z = chunk.getMinBlockZ() - LUMP; z <= chunk.getMaxBlockZ() + LUMP; z++) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            BlockState top = level.getBlockState(at.set(x, y, z));
            // Of the next chunks only such lumps, in those that are made already: the rest of their land is laid as they are made.
            boolean here = x >> 4 == chunk.x && z >> 4 == chunk.z, lump = top.is(Blocks.DIRT) && !built.holds(at);
            if (here ? !lump && !top.is(TOPS) && (!top.is(GroundFeature.EARTH) || built.holds(at)) : !lump || !built.made(new ChunkPos(at)) || built.town(new ChunkPos(at))) continue;
            // Rock is what the chunk had there, if it was made before the next one: so nothing else is to be seen of them.
            if (here && lump) lumps.add(ChunkPos.asLong(x, z));
            Look look = level.getFluidState(at.set(x, y + 1, z)).isEmpty() ? looks.at(x, y, z) : null;
            if (look == null) continue;
            if (built.holds(at.set(x, y, z))) GroundFeature.yard(level, look.ground(), at, x, y, z);
            else GroundFeature.lay(level, look.ground(), at, x, y, z, y - look.ground().depth());
        }
        Strewn strewn = new Strewn(level, chunk, built, looks);
        strewn.place();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            Look look = strewn.takes(x, z) ? null : ground(level, looks, at, x, z);
            if (look == null) continue;
            for (int i = 0; i < look.trees().size(); i++) {
                Look.Stand stand = look.trees().get(i);
                if (stand.shape().big() || !stands(seed + 211 * i, stand, x, z)) continue;
                if (strewn.near(look, stand, x, z)) break;
                BlockPos foot = at.immutable();
                long dice = Patches.dice(seed + i, x, 41, z);
                if (!built.near(foot, stand.highest() + 3, Trees.reach(stand), stand.shape().crown(), strewn::mayTake) && !built.hides(foot, Trees.high(stand, dice), Trees.reach(stand))) Trees.grow(level, foot, stand, dice, built::shut);
                break;
            }
        }
        Relief relief = new Relief(level, chunk, built, strewn);
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            Look look = strewn.takes(x, z) ? null : ground(level, looks, at, x, z);
            if (look == null || lumps.contains(ChunkPos.asLong(x, z)) || built.trodden(x, z) || !level.getBlockState(at).isAir() || built.holds(at) && !look.ground().has(level.getBlockState(at.below()))) continue;
            Growth its = grown(level, look, at, built, relief);
            if (its != null) its.place(level, at.immutable(), Patches.dice(seed, x, 19, z));
        }
        return true;
    }

    /** What grows in a free place on the land; null if nothing does. Without {@code relief} none of what keeps to its steps. */
    static @Nullable Growth grown(WorldGenLevel level, Look look, BlockPos at, Built built, @Nullable Relief relief) {
        long seed = level.getSeed();
        for (int i = 0; i < look.cover().size(); i++) {
            Look.Cover cover = look.cover().get(i);
            if (relief == null && cover.at() != Look.Step.ANYWHERE || cover.on().isPresent() && !level.getBlockState(at.below()).is(cover.on().get())) continue;
            long dice = Patches.dice(seed + 307 * i, at.getX(), 17, at.getZ());
            float thick = cover.chance() > 0 ? Math.max(0, Patches.across(seed + 401 + i, at.getX(), at.getZ(), cover.patch(), cover.chance())) : 0;
            if (Patches.roll(dice, 0) >= Math.max(cover.rest(), cover.fill() * Math.min(1, 1.6f * thick)) || cover.near().isPresent() && !cover.near().get().is(level, at) || relief != null && !relief.is(cover.at(), at.getX(), at.getZ())) continue;
            Growth its = Growth.pick(cover.things(), Patches.roll(dice, 1));
            if (!built.hides(at, its.cells().size(), 0) && !((its.cells().size() > 1 || its.is(BUSHES)) && built.seen(at.getX(), at.getZ()))) return its;
        }
        return null;
    }

    /** Puts {@code at} on the open ground of a column and says what the land is there; null if there is none of ours. */
    private static Look ground(WorldGenLevel level, Look.Here here, BlockPos.MutableBlockPos at, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        // A tree of the next chunk may hang over it already.
        while (level.getBlockState(at.set(x, y - 1, z)).is(Trees.TREES) || y > level.getMinBuildHeight() + 1 && !level.getBlockState(at).blocksMotion() && level.getFluidState(at).isEmpty()) y--;
        if (!level.getBlockState(at).is(GROUND)) return null;
        at.set(x, y, z);
        return here.at(x, y - 1, z);
    }

    /** Whether one of them stands in that very place: one place in each square of {@code every} blocks, not too near its edge. */
    private static boolean stands(long seed, Look.Stand stand, int x, int z) {
        int every = stand.every(), i = Math.floorDiv(x, every), k = Math.floorDiv(z, every), room = Math.max(1, every - 1);
        long dice = Patches.dice(seed, i, 23, k);
        if (x - i * every != (int) (room * Patches.roll(dice, 0)) || z - k * every != (int) (room * Patches.roll(dice, 1))) return false;
        return thick(seed, x, z, dice, stand.chance(), stand.rest(), stand.wide());
    }

    /** Whether the third of these dice has one there: by {@code chance} where the wood is thick, by {@code rest} where it is thin. */
    static boolean thick(long seed, int x, int z, long dice, float chance, float rest, int wide) {
        float wood = Math.clamp((Patches.waves(seed + 5, x, z, wide) - 0.3f) / 0.4f, 0f, 1f);
        return Patches.roll(dice, 2) < rest + (chance - rest) * wood;
    }
}
