package dev.apoc.mobs.npc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import net.minecraft.resources.ResourceLocation;

/**
 * How someone fights, beyond seeing and shooting (design doc, mobs: the first block of the creature AI, "四"): {@code
 * data/<namespace>/apoc_mobs/tactics/<path>.json}.
 *
 * @param coverRadius  how far, in blocks, it looks for somewhere out of sight
 * @param retreatBelow below this share of its health it falls back, out of its foe's reach, and fights on from there
 * @param retreatTo    how far from its foe, in blocks, it falls back to
 * @param investigate  how likely it is to go and look at a noise it hears, with no one to fight; else it only looks that way
 * @param throwScatter how far from where it aims what it throws lands, at most: blocks right before it, and more for each block further off
 * @param smokeFire    how ready it is to fire at one it lost sight of in smoke (in it or behind it), where it reckons they
 *                     are: 0 never, 1 always; tried again every few seconds while they stay hidden
 */
public record Tactics(float coverRadius, float retreatBelow, float retreatTo, float investigate, Scatter throwScatter, float smokeFire) {
    public static final Codec<Tactics> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(1, 64).optionalFieldOf("cover_radius", 12F).forGetter(Tactics::coverRadius),
            Codec.floatRange(0, 1).optionalFieldOf("retreat_below", 0.3F).forGetter(Tactics::retreatBelow),
            Codec.floatRange(0, 128).optionalFieldOf("retreat_to", 16F).forGetter(Tactics::retreatTo),
            Codec.floatRange(0, 1).optionalFieldOf("investigate", 0.6F).forGetter(Tactics::investigate),
            Scatter.CODEC.optionalFieldOf("throw_scatter", Scatter.DEFAULT).forGetter(Tactics::throwScatter),
            Codec.floatRange(0, 1).optionalFieldOf("smoke_fire", 0.3F).forGetter(Tactics::smokeFire)
    ).apply(i, Tactics::new));

    public static final CodecJsonLoader<Tactics> LOADER = new CodecJsonLoader<>("apoc_mobs/tactics", CODEC) {};
    /** What one has whose tactics are not in the data: a thug's. */
    public static final Tactics DEFAULT = new Tactics(12, 0.3F, 16, 0.6F, Scatter.DEFAULT, 0.3F);

    public static Tactics of(ResourceLocation id) {
        return LOADER.get(id).orElse(DEFAULT);
    }

    /** {@code [blocks near, blocks more per block off]}. */
    public record Scatter(float near, float perBlock) {
        public static final Scatter DEFAULT = new Scatter(3, 0.1F);
        static final Codec<Scatter> CODEC = Codec.floatRange(0, 100).listOf(2, 2).xmap(l -> new Scatter(l.get(0), l.get(1)), s -> java.util.List.of(s.near, s.perBlock));
    }
}
