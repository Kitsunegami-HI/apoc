package dev.apoc.land.look;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.land.ApocLand;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

/**
 * What one sort of land is like: the ground, what lies and grows on it, and its trees. {@code data/<namespace>/apoc_land/look/}.
 *
 * @param biomes the biomes of the game that look so
 * @param ground its top
 * @param cover  what is on it, each by itself, the first that comes in a place
 * @param trees  likewise
 * @param air    an atmosphere of apoc-fx that lies over it ({@link LandAir}), {@code assets/<namespace>/apoc_fx/atmosphere/}
 */
public record Look(HolderSet<Biome> biomes, Ground ground, List<Cover> cover, List<Stand> trees, Optional<ResourceLocation> air) {
    public static final ResourceKey<Registry<Look>> KEY = ResourceKey.createRegistryKey(ApocLand.id("look"));

    /** Something else than the ground's own in patches: each square of {@code patch} blocks has one by {@code chance}. */
    public record Patch(BlockState block, int patch, float chance) {
        static final Codec<Patch> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("block").forGetter(Patch::block),
                Codec.intRange(1, 128).fieldOf("patch").forGetter(Patch::patch),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Patch::chance)
        ).apply(i, Patch::new));
    }

    /** Trodden ways through it, that wind and meet: about {@code apart} blocks from one to the next, {@code wide} blocks across. */
    public record Paths(BlockState block, int apart, float wide) {
        static final Codec<Paths> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("block").forGetter(Paths::block),
                Codec.intRange(8, 256).fieldOf("apart").forGetter(Paths::apart),
                Codec.floatRange(0, 16).fieldOf("wide").forGetter(Paths::wide)
        ).apply(i, Paths::new));
    }

    /**
     * @param top     the ground, but for its patches
     * @param patches those, the first that is there
     * @param paths   and those, before them
     * @param under   what is under it, and shows on slopes
     * @param depth   how many blocks of that there are at least
     */
    public record Ground(BlockState top, List<Patch> patches, Optional<Paths> paths, BlockState under, int depth) {
        static final Codec<Ground> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("top").forGetter(Ground::top),
                Patch.CODEC.listOf().optionalFieldOf("patches", List.of()).forGetter(Ground::patches),
                Paths.CODEC.optionalFieldOf("paths").forGetter(Ground::paths),
                BlockState.CODEC.fieldOf("under").forGetter(Ground::under),
                Codec.intRange(0, 16).optionalFieldOf("depth", 2).forGetter(Ground::depth)
        ).apply(i, Ground::new));

        /** Whether {@code state} is one of the blocks it is of. */
        boolean has(BlockState state) {
            return state.is(top.getBlock()) || state.is(under.getBlock()) || patches.stream().anyMatch(p -> state.is(p.block().getBlock())) || paths.filter(p -> state.is(p.block().getBlock())).isPresent();
        }
    }

    /**
     * Plants and litter.
     *
     * @param patch  each square of so many blocks has a patch by {@code chance}
     * @param fill   how much of the ground in the middle of one is covered
     * @param rest   and how much of it everywhere else
     * @param on     the ground it keeps to; any if it says none
     * @param near   what it keeps near to, such as water; nothing if it says none
     */
    public record Cover(List<Growth> things, int patch, float chance, float fill, float rest, Optional<HolderSet<Block>> on, Optional<Near> near) {
        static final Codec<Cover> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.nonEmptyList(Growth.CODEC.listOf()).fieldOf("things").forGetter(Cover::things),
                Codec.intRange(1, 128).optionalFieldOf("patch", 8).forGetter(Cover::patch),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 0f).forGetter(Cover::chance),
                Codec.floatRange(0, 1).optionalFieldOf("fill", 0.8f).forGetter(Cover::fill),
                Codec.floatRange(0, 1).optionalFieldOf("rest", 0f).forGetter(Cover::rest),
                RegistryCodecs.homogeneousList(Registries.BLOCK).optionalFieldOf("on").forGetter(Cover::on),
                Near.CODEC.optionalFieldOf("near").forGetter(Cover::near)
        ).apply(i, Cover::new));
    }

    /** That one of {@code blocks} lies no more than {@code within} blocks off on each side, as high as the ground or a little lower. */
    public record Near(HolderSet<Block> blocks, int within) {
        /** How much lower than the ground it may lie. */
        private static final int LOWER = 2;
        static final Codec<Near> CODEC = RecordCodecBuilder.create(i -> i.group(
                RegistryCodecs.homogeneousList(Registries.BLOCK).fieldOf("blocks").forGetter(Near::blocks),
                Codec.intRange(1, 8).fieldOf("within").forGetter(Near::within)
        ).apply(i, Near::new));

        /** Whether there is some near what would grow at {@code at}. */
        boolean is(WorldGenLevel level, BlockPos at) {
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-within, -1 - LOWER, -within), at.offset(within, -1, within))) if (level.getBlockState(p).is(blocks)) return true;
            return false;
        }
    }

    /** How a tree is grown ({@link Trees}). */
    public enum Shape implements StringRepresentable {
        BROADLEAF, CEDAR, DEAD, SPAR, LEANING, STUMP, LOG, FALLEN;

        static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * Trees of one kind.
     *
     * @param trunk  what they are of; if it has an axis, it is turned as it lies
     * @param branch what their branches are of, if they show any
     * @param leaves their crowns, each of one kind; none for a dead one
     * @param every  how far apart they stand at least about, in blocks: one place in each such square
     * @param chance how many of those places have one where the wood is thick
     * @param rest   and where it is thin
     * @param wide   how far it is from where it is thick to where it is thin, in blocks
     * @param height of the trunk, from and to
     */
    public record Stand(Shape shape, BlockState trunk, Optional<BlockState> branch, List<BlockState> leaves, int every, float chance, float rest, int wide, int lowest, int highest) {
        static final Codec<Stand> CODEC = RecordCodecBuilder.create(i -> i.group(
                Shape.CODEC.fieldOf("shape").forGetter(Stand::shape),
                BlockState.CODEC.fieldOf("trunk").forGetter(Stand::trunk),
                BlockState.CODEC.optionalFieldOf("branch").forGetter(Stand::branch),
                BlockState.CODEC.listOf().optionalFieldOf("leaves", List.of()).forGetter(Stand::leaves),
                Codec.intRange(2, 16).fieldOf("every").forGetter(Stand::every),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Stand::chance),
                Codec.floatRange(0, 1).optionalFieldOf("rest", 0f).forGetter(Stand::rest),
                Codec.intRange(4, 256).optionalFieldOf("wide", 48).forGetter(Stand::wide),
                Codec.intRange(1, 32).fieldOf("lowest").forGetter(Stand::lowest),
                Codec.intRange(1, 32).fieldOf("highest").forGetter(Stand::highest)
        ).apply(i, Stand::new));
    }

    public static final Codec<Look> CODEC = RecordCodecBuilder.create(i -> i.group(
            RegistryCodecs.homogeneousList(Registries.BIOME).fieldOf("biomes").forGetter(Look::biomes),
            Ground.CODEC.fieldOf("ground").forGetter(Look::ground),
            Cover.CODEC.listOf().optionalFieldOf("cover", List.of()).forGetter(Look::cover),
            Stand.CODEC.listOf().optionalFieldOf("trees", List.of()).forGetter(Look::trees),
            ResourceLocation.CODEC.optionalFieldOf("air").forGetter(Look::air)
    ).apply(i, Look::new));

    /** Which look each place of a level has. For one chunk's turn; two sorts of land go over into each other in tongues, not along a line. */
    static final class Here {
        private static final int BLEND = 9;
        private final WorldGenLevel level;
        private final List<Look> looks;
        private final Map<Holder<Biome>, Optional<Look>> known = new HashMap<>();

        Here(WorldGenLevel level) {
            this.level = level;
            this.looks = level.registryAccess().registryOrThrow(KEY).stream().toList();
        }

        /** That of the column whose top is at {@code y}; null if the land there is not ours. */
        Look at(int x, int y, int z) {
            long seed = level.getSeed();
            int bx = x + Math.round((Patches.waves(seed + 71, x, z, 7) - 0.5f) * 2 * BLEND), bz = z + Math.round((Patches.waves(seed + 73, x, z, 7) - 0.5f) * 2 * BLEND);
            Holder<Biome> biome = level.getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(y), QuartPos.fromBlock(bz));
            // Caves reach up to where a hollow in the land is open to the sky: that is still of the land round it.
            if (biome.is(Tags.Biomes.IS_CAVE)) biome = level.getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(level.getMaxBuildHeight() - 1), QuartPos.fromBlock(bz));
            return known.computeIfAbsent(biome, b -> looks.stream().filter(l -> l.biomes.contains(b)).findFirst()).orElse(null);
        }
    }
}
