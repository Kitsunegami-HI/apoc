package dev.apoc.land.look;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.land.ApocLand;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.Tags;

/**
 * What one sort of land is like: the ground, what lies and grows on it, and its trees; or a sea, which has its air and nothing else. {@code data/<namespace>/apoc_land/look/}.
 *
 * @param biomes the biomes of the game that look so
 * @param land   its top, {@code ground} in the data; none for a sea
 * @param cover  what is on it, each by itself, the first that comes in a place
 * @param trees  likewise; those too thick for one block come before all others ({@link Strewn})
 * @param air    an atmosphere of apoc-fx that lies over it ({@link LandAir}), {@code assets/<namespace>/apoc_fx/atmosphere/}
 * @param within other looks that lie in it, the first that is there
 * @param pieces small things of several blocks strewn over it
 * @param heard  what is heard in it at its hour. <b>From batch 4.</b>
 * @param shelf  the ice along its waters
 * @param drift  snow that lies in layers against its steps: a block with {@code layers}
 */
public record Look(HolderSet<Biome> biomes, Optional<Ground> land, List<Cover> cover, List<Stand> trees, Optional<ResourceLocation> air, List<Within> within, List<Pieces> pieces, List<Heard> heard, Optional<Shelf> shelf, Optional<BlockState> drift) {
    public static final ResourceKey<Registry<Look>> KEY = ResourceKey.createRegistryKey(ApocLand.id("look"));

    /**
     * What the format has already and nobody makes anything of before that batch of the wild. A look, or a way, that says it is refused
     * until then, so that nobody waits for what does not come; who builds it takes this away, and "From batch" in the text.
     */
    public static <T> Codec<T> from(int batch, Codec<T> codec) {
        return from(batch, codec, v -> true);
    }

    /** Likewise, but only of what is {@code later}: the rest is made already. */
    private static <T> Codec<T> from(int batch, Codec<T> codec, Predicate<T> later) {
        return codec.validate(v -> later.test(v) ? DataResult.error(() -> "nothing is made of this before batch " + batch + ": " + v) : DataResult.success(v));
    }

    private static <E extends Enum<E> & StringRepresentable> Codec<E> named(Supplier<E[]> values) {
        return StringRepresentable.fromEnum(values);
    }

    private static <T> Codec<List<T>> two(Codec<T> codec) {
        return codec.listOf(2, 2);
    }

    /** Where a patch lies, by the lie of the land: high against what is round it, low, or on the edges of its steps where it is steep. */
    public enum Lie implements StringRepresentable {
        ANYWHERE, HIGH, LOW, STEEP;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Something else than the ground's own in patches: each square of {@code patch} blocks has one by {@code chance}.
     *
     * @param where only on land that lies so; {@code steep} goes all the way down such a step. <b>{@code high} and {@code low} from batch 3.</b>
     */
    public record Patch(BlockState block, int patch, float chance, Lie where) {
        static final Codec<Patch> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("block").forGetter(Patch::block),
                Codec.intRange(1, 128).fieldOf("patch").forGetter(Patch::patch),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Patch::chance),
                from(3, named(Lie::values), lie -> lie == Lie.HIGH || lie == Lie.LOW).optionalFieldOf("where", Lie.ANYWHERE).forGetter(Patch::where)
        ).apply(i, Patch::new));
    }

    /**
     * Trodden ways through it, that wind and meet: about {@code apart} blocks from one to the next, {@code wide} blocks across.
     *
     * @param step stairs, that are set into it where it climbs; their {@code facing} is the way up. No tree stands on a path that has them
     * @param worn how much of it is gone, in patches
     */
    public record Paths(BlockState block, int apart, float wide, Optional<BlockState> step, float worn) {
        static final Codec<Paths> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("block").forGetter(Paths::block),
                Codec.intRange(8, 256).fieldOf("apart").forGetter(Paths::apart),
                Codec.floatRange(0, 16).fieldOf("wide").forGetter(Paths::wide),
                BlockState.CODEC.optionalFieldOf("step").forGetter(Paths::step),
                Codec.floatRange(0, 1).optionalFieldOf("worn", 0f).forGetter(Paths::worn)
        ).apply(i, Paths::new));
    }

    /**
     * Cracks, one block wide, that run through it as a net: along the lines half way up {@link Patches#waves}.
     *
     * @param wide  how far those are from one another, about; each of the numbers is a net of its own, one across the other
     * @param over  only where the land is more than that share cracked, in stretches of some 60 blocks: 0 everywhere, 1 nowhere
     * @param line  what a crack is of
     * @param cross and where two meet
     * @param dig   how deep that lies under the ground
     */
    public record Veins(List<Integer> wide, float over, BlockState line, BlockState cross, int dig) {
        static final Codec<Veins> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.nonEmptyList(Codec.intRange(4, 512).listOf()).fieldOf("wide").forGetter(Veins::wide),
                Codec.floatRange(0, 1).optionalFieldOf("over", 0f).forGetter(Veins::over),
                BlockState.CODEC.fieldOf("line").forGetter(Veins::line),
                BlockState.CODEC.fieldOf("cross").forGetter(Veins::cross),
                Codec.intRange(0, 4).optionalFieldOf("dig", 0).forGetter(Veins::dig)
        ).apply(i, Veins::new));
    }

    /**
     * Fields on shelves, one {@code step} over the other, where a slope is neither flat nor steep.
     *
     * @param slope  from how steep to how steep, in blocks a block
     * @param wall   what holds the edge of each
     * @param fallen how much of a wall has come down, and
     * @param rubble what lies there: one walks up over it
     * @param wet    how many of the shelves hold water, and
     * @param bed    what is under that
     */
    public record Terraces(int step, List<Float> slope, BlockState wall, float fallen, BlockState rubble, float wet, BlockState bed) {
        static final Codec<Terraces> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(2, 4).optionalFieldOf("step", 2).forGetter(Terraces::step),
                two(Codec.floatRange(0, 2)).optionalFieldOf("slope", List.of(0.09f, 0.55f)).forGetter(Terraces::slope),
                BlockState.CODEC.fieldOf("wall").forGetter(Terraces::wall),
                Codec.floatRange(0, 1).optionalFieldOf("fallen", 0.15f).forGetter(Terraces::fallen),
                BlockState.CODEC.fieldOf("rubble").forGetter(Terraces::rubble),
                Codec.floatRange(0, 1).optionalFieldOf("wet", 0f).forGetter(Terraces::wet),
                BlockState.CODEC.fieldOf("bed").forGetter(Terraces::bed)
        ).apply(i, Terraces::new));
    }

    /**
     * Small round waters, sunk by steps.
     *
     * @param every  one place for one in each square of so many blocks, by {@code chance}
     * @param radius from and to
     * @param down   how deep each step lies under the rim, from outside in; the water stands two under it
     * @param bed    what is under the water, and
     * @param shore  what the steps down to it are of
     */
    public record Pools(int every, float chance, List<Float> radius, List<Integer> down, BlockState bed, BlockState shore) {
        static final Codec<Pools> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(8, 128).fieldOf("every").forGetter(Pools::every),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Pools::chance),
                two(Codec.floatRange(1, 8)).optionalFieldOf("radius", List.of(3.2f, 6.6f)).forGetter(Pools::radius),
                ExtraCodecs.nonEmptyList(Codec.intRange(1, 6).listOf()).optionalFieldOf("down", List.of(1, 2, 4)).forGetter(Pools::down),
                BlockState.CODEC.fieldOf("bed").forGetter(Pools::bed),
                BlockState.CODEC.fieldOf("shore").forGetter(Pools::shore)
        ).apply(i, Pools::new));
    }

    /**
     * @param top     the ground, but for its patches
     * @param patches those, the first that is there
     * @param paths   and those, before them
     * @param under   what is under it, and shows on slopes
     * @param depth   how many blocks of that there are at least
     * @param veins    cracks. <b>From batch 3.</b>
     * @param terraces old fields on a slope. <b>From batch 4.</b>
     * @param pools    small waters. <b>From batch 3.</b>
     * @param rock     what bare stone of the game's is where it lies open ({@code #minecraft:base_stone_overworld}); it stays as it is if this says none
     */
    public record Ground(BlockState top, List<Patch> patches, Optional<Paths> paths, BlockState under, int depth, Optional<Veins> veins, Optional<Terraces> terraces, Optional<Pools> pools, Optional<BlockState> rock) {
        static final Codec<Ground> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("top").forGetter(Ground::top),
                Patch.CODEC.listOf().optionalFieldOf("patches", List.of()).forGetter(Ground::patches),
                Paths.CODEC.optionalFieldOf("paths").forGetter(Ground::paths),
                BlockState.CODEC.fieldOf("under").forGetter(Ground::under),
                Codec.intRange(0, 16).optionalFieldOf("depth", 2).forGetter(Ground::depth),
                from(3, Veins.CODEC).optionalFieldOf("veins").forGetter(Ground::veins),
                from(4, Terraces.CODEC).optionalFieldOf("terraces").forGetter(Ground::terraces),
                from(3, Pools.CODEC).optionalFieldOf("pools").forGetter(Ground::pools),
                BlockState.CODEC.optionalFieldOf("rock").forGetter(Ground::rock)
        ).apply(i, Ground::new));

        /** Whether {@code state} is one of the blocks it is of. */
        boolean has(BlockState state) {
            return state.is(top.getBlock()) || state.is(under.getBlock()) || patches.stream().anyMatch(p -> state.is(p.block().getBlock())) || paths.filter(p -> state.is(p.block().getBlock())).isPresent() || rock.filter(r -> state.is(r.getBlock())).isPresent();
        }
    }

    /** Ice that stands out from the banks over open water, about {@code wide} blocks, here more and there less. */
    public record Shelf(BlockState block, float wide) {
        /** How far one ever goes. */
        static final int MOST = 6;
        static final Codec<Shelf> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("block").forGetter(Shelf::block),
                Codec.floatRange(0, 4).fieldOf("wide").forGetter(Shelf::wide)
        ).apply(i, Shelf::new));
    }

    /** Where on the steps of the land something grows: anywhere; on the edge of one, where the ground beside it is lower; or at the foot of one, where it is higher. */
    public enum Step implements StringRepresentable {
        ANYWHERE, EDGE, FOOT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** On what something grows: on the ground, hanging under wood, or at the side of a trunk. */
    public enum Hold implements StringRepresentable {
        GROUND, UNDER, SIDE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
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
     * @param at     only there on the steps of the land: that is what makes a hillside of blocks a wild one
     * @param where  on what it grows. <b>From batch 3.</b>
     */
    public record Cover(List<Growth> things, int patch, float chance, float fill, float rest, Optional<HolderSet<Block>> on, Optional<Near> near, Step at, Hold where) {
        static final Codec<Cover> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.nonEmptyList(Growth.CODEC.listOf()).fieldOf("things").forGetter(Cover::things),
                Codec.intRange(1, 128).optionalFieldOf("patch", 8).forGetter(Cover::patch),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 0f).forGetter(Cover::chance),
                Codec.floatRange(0, 1).optionalFieldOf("fill", 0.8f).forGetter(Cover::fill),
                Codec.floatRange(0, 1).optionalFieldOf("rest", 0f).forGetter(Cover::rest),
                RegistryCodecs.homogeneousList(Registries.BLOCK).optionalFieldOf("on").forGetter(Cover::on),
                Near.CODEC.optionalFieldOf("near").forGetter(Cover::near),
                named(Step::values).optionalFieldOf("at", Step.ANYWHERE).forGetter(Cover::at),
                from(3, named(Hold::values)).optionalFieldOf("where", Hold.GROUND).forGetter(Cover::where)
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
        BROADLEAF, CEDAR, DEAD, SPAR, LEANING, STUMP, LOG, FALLEN,
        /** In the snow: a conifer whose live branches begin at the ground, and a slim bare tree whose limbs all go up. */
        FIR, BIRCH,
        /** Old ones, too thick for one block: a conifer, a broad tree, and one that is dead and broken off. */
        GREAT, ELDER, SNAG;

        /** Whether it reaches out only high up: the rest of it is a stem. */
        boolean crown() {
            return this == BROADLEAF || this == CEDAR || this == DEAD || this == SPAR || this == BIRCH;
        }

        boolean big() {
            return this == GREAT || this == ELDER || this == SNAG;
        }

        static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What a trunk three blocks thick is put together of: templates, set one on the other, each with its middle over the tree's.
     *
     * @param roots the lowest, as wide as five blocks
     * @param first the first length over them, if it is another than
     * @param trunk those that follow
     * @param top   and the last, that thins or is broken off; without one the trunk forks there
     */
    public record Parts(ResourceLocation roots, Optional<ResourceLocation> first, ResourceLocation trunk, Optional<ResourceLocation> top) {
        static final Codec<Parts> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("roots").forGetter(Parts::roots),
                ResourceLocation.CODEC.optionalFieldOf("first").forGetter(Parts::first),
                ResourceLocation.CODEC.fieldOf("trunk").forGetter(Parts::trunk),
                ResourceLocation.CODEC.optionalFieldOf("top").forGetter(Parts::top)
        ).apply(i, Parts::new));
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
     * @param lowest of the trunk, how high; and
     * @param highest how high at most
     * @param bare   of an old one: how much of it has no live branch, from the foot up
     * @param room   of an old one: so near its ground no other tree stands, in blocks
     * @param on     what grows on it. <b>From batch 3.</b>
     * @param parts  what an old one three blocks thick is of; without them it is of two by two trunks
     * @param before what lies on the ground before an old one, on one side
     */
    public record Stand(Shape shape, BlockState trunk, Optional<BlockState> branch, List<BlockState> leaves, int every, float chance, float rest, int wide, int lowest, int highest, float bare, int room, List<Cover> on, Optional<Parts> parts, Optional<Growth> before) {
        static final Codec<Stand> CODEC = RecordCodecBuilder.create(i -> i.group(
                Shape.CODEC.fieldOf("shape").forGetter(Stand::shape),
                BlockState.CODEC.fieldOf("trunk").forGetter(Stand::trunk),
                BlockState.CODEC.optionalFieldOf("branch").forGetter(Stand::branch),
                BlockState.CODEC.listOf().optionalFieldOf("leaves", List.of()).forGetter(Stand::leaves),
                Codec.intRange(2, 512).fieldOf("every").forGetter(Stand::every),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Stand::chance),
                Codec.floatRange(0, 1).optionalFieldOf("rest", 0f).forGetter(Stand::rest),
                Codec.intRange(4, 256).optionalFieldOf("wide", 48).forGetter(Stand::wide),
                Codec.intRange(1, 40).fieldOf("lowest").forGetter(Stand::lowest),
                Codec.intRange(1, 40).fieldOf("highest").forGetter(Stand::highest),
                Codec.floatRange(0, 1).optionalFieldOf("bare", 0.55f).forGetter(Stand::bare),
                Codec.intRange(0, 8).optionalFieldOf("room", 2).forGetter(Stand::room),
                from(3, Cover.CODEC.listOf()).optionalFieldOf("on", List.of()).forGetter(Stand::on),
                Parts.CODEC.optionalFieldOf("parts").forGetter(Stand::parts),
                Growth.CODEC.optionalFieldOf("before").forGetter(Stand::before)
        ).apply(i, Stand::new));
    }

    /** Another look that lies in this one where {@link Patches#waves} {@code wide} blocks across are over {@code over}: at .5 half of it. */
    public record Within(ResourceLocation look, int wide, float over) {
        static final Codec<Within> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("look").forGetter(Within::look),
                Codec.intRange(16, 512).fieldOf("wide").forGetter(Within::wide),
                Codec.floatRange(0, 1).fieldOf("over").forGetter(Within::over)
        ).apply(i, Within::new));
    }

    /**
     * Small things of several blocks, each a template of 13 by 13 at most, with nothing in it to be searched and nobody. The lowest layer of one is
     * the ground, where it brings any; what stands on that settles on the land, each thing by itself, and all is turned the way that is most level.
     *
     * @param templates one of them, each as likely
     * @param every     as of trees ({@link Stand}), {@code chance}, {@code rest} and {@code wide} too
     * @param slope     how uneven the ground may be under all of it
     * @param room      so near no tree stands, in blocks
     */
    public record Pieces(List<ResourceLocation> templates, int every, float chance, float rest, int wide, int slope, int room) {
        static final Codec<Pieces> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.nonEmptyList(ResourceLocation.CODEC.listOf()).fieldOf("templates").forGetter(Pieces::templates),
                Codec.intRange(2, 512).fieldOf("every").forGetter(Pieces::every),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Pieces::chance),
                Codec.floatRange(0, 1).optionalFieldOf("rest", 0f).forGetter(Pieces::rest),
                Codec.intRange(4, 256).optionalFieldOf("wide", 48).forGetter(Pieces::wide),
                Codec.intRange(0, 8).optionalFieldOf("slope", 2).forGetter(Pieces::slope),
                Codec.intRange(0, 8).optionalFieldOf("room", 2).forGetter(Pieces::room)
        ).apply(i, Pieces::new));
    }

    /** A sound from {@code off} blocks away, from and to, on some side, between two {@code hours} of the day (17.5 is half past five), every so many ticks, from and to. */
    public record Heard(ResourceLocation sound, List<Float> hours, List<Integer> every, List<Integer> off) {
        static final Codec<Heard> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("sound").forGetter(Heard::sound),
                two(Codec.floatRange(0, 24)).optionalFieldOf("hours", List.of(0f, 24f)).forGetter(Heard::hours),
                two(ExtraCodecs.POSITIVE_INT).fieldOf("every").forGetter(Heard::every),
                two(Codec.intRange(1, 128)).optionalFieldOf("off", List.of(24, 48)).forGetter(Heard::off)
        ).apply(i, Heard::new));
    }

    public static final Codec<Look> CODEC = RecordCodecBuilder.<Look>create(i -> i.group(
            RegistryCodecs.homogeneousList(Registries.BIOME).fieldOf("biomes").forGetter(Look::biomes),
            Ground.CODEC.optionalFieldOf("ground").forGetter(Look::land),
            Cover.CODEC.listOf().optionalFieldOf("cover", List.of()).forGetter(Look::cover),
            Stand.CODEC.listOf().optionalFieldOf("trees", List.of()).forGetter(Look::trees),
            ResourceLocation.CODEC.optionalFieldOf("air").forGetter(Look::air),
            Within.CODEC.listOf().optionalFieldOf("within", List.of()).forGetter(Look::within),
            Pieces.CODEC.listOf().optionalFieldOf("pieces", List.of()).forGetter(Look::pieces),
            from(4, Heard.CODEC.listOf()).optionalFieldOf("heard", List.of()).forGetter(Look::heard),
            Shelf.CODEC.optionalFieldOf("shelf").forGetter(Look::shelf),
            BlockState.CODEC.validate(s -> s.hasProperty(BlockStateProperties.LAYERS) ? DataResult.success(s) : DataResult.error(() -> "it has no layers: " + s)).optionalFieldOf("drift").forGetter(Look::drift)
    ).apply(i, Look::new)).validate(l -> l.land.isPresent() || l.cover.isEmpty() && l.trees.isEmpty() && l.pieces.isEmpty() && l.shelf.isEmpty() && l.drift.isEmpty() ? DataResult.success(l) : DataResult.error(() -> "nothing is on a look without a ground"));

    /** Those that are land: all but the seas. Only these are asked for their {@link #ground()}. */
    public static Stream<Look> lands(Registry<Look> all) {
        return all.stream().filter(l -> l.land.isPresent());
    }

    /** Its top. A sea has none. */
    public Ground ground() {
        return land.orElseThrow();
    }

    /** This look, or that of those {@link #within} it which is there. */
    public Look in(Registry<Look> all, long seed, int x, int z) {
        for (Within w : within) if (Patches.waves(seed + 83, x, z, w.wide()) > w.over() && all.get(w.look()) != null) return all.get(w.look());
        return this;
    }

    /** Which look each place of a level has. For one chunk's turn; two sorts of land go over into each other in tongues, not along a line. */
    public static final class Here {
        private static final int BLEND = 9;
        private final WorldGenLevel level;
        private final Registry<Look> all;
        private final List<Look> looks;
        private final Map<Holder<Biome>, Optional<Look>> known = new HashMap<>();
        /** How far off the land is looked for that a bank is of, and how fine, in blocks. */
        private static final int FAR = 32, FINE = 8;
        private final Map<Long, Optional<Look>> banks = new HashMap<>(), about = new HashMap<>(), off = new HashMap<>();

        public Here(WorldGenLevel level) {
            this.level = level;
            this.all = level.registryAccess().registryOrThrow(KEY);
            this.looks = lands(all).toList();
        }

        /** The column whose biome tells what the land is at {@code x, z}. */
        public static BlockPos asked(long seed, int x, int z) {
            return new BlockPos(x + Math.round((Patches.waves(seed + 71, x, z, 7) - 0.5f) * 2 * BLEND), 0, z + Math.round((Patches.waves(seed + 73, x, z, 7) - 0.5f) * 2 * BLEND));
        }

        /** That of the column whose top is at {@code y}; null if the land there is not ours. */
        public Look at(int x, int y, int z) {
            BlockPos asked = asked(level.getSeed(), x, z);
            int bx = asked.getX(), bz = asked.getZ();
            Holder<Biome> biome = level.getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(y), QuartPos.fromBlock(bz));
            // Caves reach up to where a hollow in the land is open to the sky: that is still of the land round it.
            if (biome.is(Tags.Biomes.IS_CAVE)) biome = level.getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(level.getMaxBuildHeight() - 1), QuartPos.fromBlock(bz));
            Look its = of(biome).map(l -> l.in(all, level.getSeed(), bx, bz)).orElse(null);
            // A river's banks are of the land it runs through. (Beaches and stony shores have no soil.)
            if (its != null || !biome.is(BiomeTags.IS_RIVER)) return its;
            return banks.computeIfAbsent(ChunkPos.asLong(QuartPos.fromBlock(bx), QuartPos.fromBlock(bz)), q -> beside(bx & ~3, bz & ~3)).map(l -> l.in(all, level.getSeed(), bx, bz)).orElse(null);
        }

        /** Whether {@code look} is there, by the noise alone, so also where no chunk is yet; none is by a river. */
        boolean off(Look look, int x, int z) {
            BlockPos asked = asked(level.getSeed(), x, z);
            int bx = asked.getX(), bz = asked.getZ();
            // Of one that lies in others it is cheap to tell where it is not.
            if (look.biomes.size() == 0 && looks.stream().noneMatch(l -> !l.within.isEmpty() && l.in(all, level.getSeed(), bx, bz) == look)) return false;
            return off.computeIfAbsent(ChunkPos.asLong(QuartPos.fromBlock(bx), QuartPos.fromBlock(bz)), q -> of(level.getUncachedNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(level.getMaxBuildHeight() - 1), QuartPos.fromBlock(bz))))
                    .filter(l -> l.in(all, level.getSeed(), bx, bz) == look).isPresent();
        }

        /** All that are land. */
        List<Look> all() {
            return looks;
        }

        private Optional<Look> of(Holder<Biome> biome) {
            return known.computeIfAbsent(biome, b -> looks.stream().filter(l -> l.biomes.contains(b)).findFirst());
        }

        /** The look nearest to there, by the land's own noise: so it is the same whichever chunk is first. */
        private Optional<Look> beside(int x, int z) {
            Optional<Look> best = Optional.empty();
            double least = FAR * FAR + 1;
            for (int i = Math.floorDiv(x - FAR, FINE); i <= Math.floorDiv(x + FAR, FINE); i++) for (int k = Math.floorDiv(z - FAR, FINE); k <= Math.floorDiv(z + FAR, FINE); k++) {
                int cx = i * FINE + FINE / 2, cz = k * FINE + FINE / 2;
                double away = Mth.square((double) cx - x) + Mth.square((double) cz - z);
                if (away >= least) continue;
                Optional<Look> its = about.computeIfAbsent(ChunkPos.asLong(i, k), q -> of(level.getUncachedNoiseBiome(QuartPos.fromBlock(cx), QuartPos.fromBlock(level.getMaxBuildHeight() - 1), QuartPos.fromBlock(cz))));
                if (its.isEmpty()) continue;
                least = away;
                best = its;
            }
            return best;
        }
    }
}
