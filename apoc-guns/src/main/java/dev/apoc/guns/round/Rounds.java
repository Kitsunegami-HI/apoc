package dev.apoc.guns.round;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

/**
 * Rounds in the order they will be fired, such as those in a gun: the one in the chamber first, then those in the magazine
 * from the top down. Alike ones beside each other are told as one run. A gun of nothing but ordinary rounds has none of
 * this: it is only kept where there are special ones.
 */
public record Rounds(List<Run> runs) {
    /** @param round the special round they are; empty for the ordinary one */
    public record Run(Optional<ResourceLocation> round, int count) {
        static final Codec<Run> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.optionalFieldOf("round").forGetter(Run::round),
                ExtraCodecs.POSITIVE_INT.fieldOf("count").forGetter(Run::count)
        ).apply(i, Run::new));
        static final StreamCodec<ByteBuf, Run> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Run::round,
                ByteBufCodecs.VAR_INT, Run::count,
                Run::new);
    }

    public static final Rounds NONE = new Rounds(List.of());
    public static final Codec<Rounds> CODEC = Run.CODEC.listOf().xmap(Rounds::new, Rounds::runs);
    public static final StreamCodec<ByteBuf, Rounds> STREAM_CODEC = Run.STREAM_CODEC.apply(ByteBufCodecs.list()).map(Rounds::new, Rounds::runs);

    public Rounds {
        List<Run> merged = new ArrayList<>();
        for (Run run : runs) {
            if (run.count <= 0) continue;
            if (!merged.isEmpty() && merged.getLast().round.equals(run.round)) merged.set(merged.size() - 1, new Run(run.round, merged.getLast().count + run.count));
            else merged.add(run);
        }
        runs = List.copyOf(merged);
    }

    public static Rounds of(Optional<ResourceLocation> round, int count) {
        return new Rounds(List.of(new Run(round, count)));
    }

    public static Rounds ordinary(int count) {
        return of(Optional.empty(), count);
    }

    public int size() {
        return runs.stream().mapToInt(Run::count).sum();
    }

    /** Whether there is no special one among them. */
    public boolean ordinary() {
        return runs.stream().allMatch(run -> run.round.isEmpty());
    }

    /** How many of them are special. */
    public int special() {
        return runs.stream().filter(run -> run.round.isPresent()).mapToInt(Run::count).sum();
    }

    /** The special round that is fired next; empty if an ordinary one is, or none. */
    public Optional<ResourceLocation> next() {
        return runs.isEmpty() ? Optional.empty() : runs.getFirst().round;
    }

    /** {@code count} of them from the {@code from}th on, or as many as there are. */
    public Rounds part(int from, int count) {
        List<Run> part = new ArrayList<>();
        int at = 0;
        for (Run run : runs) {
            part.add(new Run(run.round, Math.min(at + run.count, from + count) - Math.max(at, from)));
            at += run.count;
        }
        return new Rounds(part);
    }

    /** Those past the first {@code count}. */
    public Rounds after(int count) {
        return part(count, size());
    }

    /** These, then {@code others}. */
    public Rounds then(Rounds others) {
        List<Run> all = new ArrayList<>(runs);
        all.addAll(others.runs);
        return new Rounds(all);
    }

    /**
     * What these have become, now that the gun counts {@code all} rounds, {@code chambered} of them (none, or one) in its
     * chamber. If there are fewer, the first have been fired. If there are more, the first of {@code taken} have been put
     * in one after the other, each on top of the last; and, past those, ordinary ones. They go in under the one in the
     * chamber.
     */
    public Rounds counted(int all, int chambered, Rounds taken) {
        int more = all - size();
        if (more <= 0) return more == 0 ? this : after(-more);
        Rounds loaded = taken.part(0, more);
        loaded = loaded.then(ordinary(more - loaded.size()));
        int under = Math.min(chambered, size());
        return part(0, under).then(new Rounds(loaded.runs.reversed())).then(after(under));
    }
}
