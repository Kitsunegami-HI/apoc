package dev.apoc.land.place;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Growth;
import dev.apoc.land.look.Look;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a way is of, one that brings to a place or runs between its buildings ({@link Track}): {@code
 * data/<namespace>/apoc_land/way/}. One that says {@code beside} alone is no way, but what a lead has at its sides.
 *
 * @param across what lies on it, from the middle outwards
 * @param steps  stairs, a straight row of them as wide as the way, set into the land where it climbs: it does so only where it runs along the blocks. One without has bare steps, wherever
 * @param sill   what lies on the edge of a bare step instead of what is on the way: its side is all one sees of it from below
 * @param worn   how much of it is gone at its far end, and the land's own ground is there again; at the door it is whole, and so it is before and behind each stair
 * @param beside what stands beside it now and then
 * @param along  strokes on its middle line. <b>From batch 4.</b>
 */
public record Way(List<Ring> across, Optional<BlockState> steps, Optional<BlockState> sill, float worn, List<Beside> beside, List<Stroke> along) {
    public static final ResourceKey<Registry<Way>> KEY = ResourceKey.createRegistryKey(ApocLand.id("way"));

    /**
     * What lies up to {@code half} blocks from the middle, beyond the ring before it; the land's own ground if it names no block.
     *
     * @param faces whether its {@code facing} is along the way or out from its middle. <b>From batch 3.</b>
     */
    public record Ring(Optional<BlockState> block, float half, Optional<Faces> faces) {
        static final Codec<Ring> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.optionalFieldOf("block").forGetter(Ring::block),
                Codec.floatRange(0.5f, 8).fieldOf("half").forGetter(Ring::half),
                Look.from(3, StringRepresentable.fromEnum(Faces::values)).optionalFieldOf("faces").forGetter(Ring::faces)
        ).apply(i, Ring::new));
    }

    public enum Faces implements StringRepresentable {
        ALONG, OUT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A block instead of what lies there, {@code length} blocks long in each {@code every}. */
    public record Stroke(BlockState block, int length, int every) {
        static final Codec<Stroke> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("block").forGetter(Stroke::block),
                Codec.intRange(1, 64).fieldOf("long").forGetter(Stroke::length),
                Codec.intRange(1, 64).fieldOf("every").forGetter(Stroke::every)
        ).apply(i, Stroke::new));
    }

    /** On which side something stands: where the land falls away from the way, where it rises, or on both; on the other if there is no room for it. */
    public enum Side implements StringRepresentable {
        LOW, HIGH, BOTH;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Something that stands beside it, its front to the way.
     *
     * @param things one of them
     * @param off    how far from the middle, in blocks
     * @param first  how far from the door the first is, and
     * @param every  each next one from the one before
     * @param chance how many of them are there
     * @param count  properties that count them from the door: the values of each, the nearest first; there are no more of them than values
     * @param land   only in land of these looks; in any if it names none
     */
    public record Beside(List<Growth> things, float off, Side side, int first, int every, float chance, Map<String, List<String>> count, List<ResourceLocation> land) {
        public Beside(List<Growth> things, float off, Side side, int first, int every, float chance, Map<String, List<String>> count) {
            this(things, off, side, first, every, chance, count, List.of());
        }

        static final Codec<Beside> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.nonEmptyList(Growth.CODEC.listOf()).fieldOf("things").forGetter(Beside::things),
                Codec.floatRange(0.5f, 12).fieldOf("off").forGetter(Beside::off),
                StringRepresentable.fromEnum(Side::values).optionalFieldOf("side", Side.BOTH).forGetter(Beside::side),
                Codec.intRange(0, 96).optionalFieldOf("first", 8).forGetter(Beside::first),
                Codec.intRange(1, 96).fieldOf("every").forGetter(Beside::every),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1f).forGetter(Beside::chance),
                Codec.unboundedMap(Codec.STRING, ExtraCodecs.nonEmptyList(Codec.STRING.listOf())).optionalFieldOf("count", Map.of()).forGetter(Beside::count),
                ResourceLocation.CODEC.listOf().optionalFieldOf("land", List.of()).forGetter(Beside::land)
        ).apply(i, Beside::new));

        /** The most there are of it. */
        int most() {
            return count.values().stream().mapToInt(List::size).min().orElse(Integer.MAX_VALUE);
        }
    }

    public static final Codec<Way> CODEC = RecordCodecBuilder.<Way>create(i -> i.group(
            Ring.CODEC.listOf().optionalFieldOf("across", List.of()).forGetter(Way::across),
            BlockState.CODEC.optionalFieldOf("steps").forGetter(Way::steps),
            BlockState.CODEC.optionalFieldOf("sill").forGetter(Way::sill),
            Codec.floatRange(0, 1).optionalFieldOf("worn", 0f).forGetter(Way::worn),
            Beside.CODEC.listOf().optionalFieldOf("beside", List.of()).forGetter(Way::beside),
            Look.from(4, Stroke.CODEC.listOf()).optionalFieldOf("along", List.of()).forGetter(Way::along)
    ).apply(i, Way::new)).validate(w -> {
        for (int i = 1; i < w.across.size(); i++) if (w.across.get(i).half <= w.across.get(i - 1).half) return DataResult.error(() -> "the rings of a way are told from its middle outwards");
        return w.across.isEmpty() && w.beside.isEmpty() ? DataResult.error(() -> "a way of nothing") : DataResult.success(w);
    });

    /** From its middle to its edge; 0 for what is no way itself. */
    public float half() {
        return across.isEmpty() ? 0 : across.getLast().half;
    }
}
