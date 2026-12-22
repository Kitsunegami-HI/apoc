package dev.apoc.anomaly.marker;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * What an anomaly marker's block entity data says. Places are from the middle of the marker's own floor, in blocks, as the
 * building is written (the marker facing north); they turn with it.
 *
 * @param anomaly which: a kind's name, or several to draw one from ({@code [{"id": …, "weight": …}]})
 * @param chance  that there is one at all, each refresh of the map
 * @param at      where it is: half a block up without it, as a ball's middle; a column's foot is best at {@code [0, 0, 0]}
 * @param radius  instead of its kind's, if more than 0
 * @param height  the same
 * @param area    for a kind whose shape is an area: two opposite corners, as blocks from the marker's, both in it
 * @param route   where one that moves goes, from point to point and from the last back to the first
 * @param exit    where one that carries off whoever walks in takes them: where their feet are then
 * @param grounded a column's foot is on the ground straight below it instead, however far down that is, and its top where it
 *                would be: for a building in the air, which does not know how high it hangs
 */
public record AnomalyMarker(List<One> anomaly, float chance, Vec3 at, float radius, float height, Optional<List<BlockPos>> area, List<Vec3> route,
                            Optional<Placement.Exit> exit, boolean grounded) {
    /** One it may be. */
    public record One(ResourceLocation id, int weight) {
        public static final Codec<One> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(One::id),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(One::weight)
        ).apply(i, One::new));
    }

    private static final Codec<List<One>> ONE_OR_MORE = Codec.withAlternative(One.CODEC.listOf(), ResourceLocation.CODEC, id -> List.of(new One(id, 1)));
    public static final Codec<AnomalyMarker> CODEC = RecordCodecBuilder.create(i -> i.group(
            ONE_OR_MORE.optionalFieldOf("anomaly", List.of()).forGetter(AnomalyMarker::anomaly),
            Codec.floatRange(0, 1).optionalFieldOf("chance", 1f).forGetter(AnomalyMarker::chance),
            Vec3.CODEC.optionalFieldOf("at", new Vec3(0, 0.5, 0)).forGetter(AnomalyMarker::at),
            Codec.floatRange(0, 32).optionalFieldOf("radius", 0f).forGetter(AnomalyMarker::radius),
            Codec.floatRange(0, 64).optionalFieldOf("height", 0f).forGetter(AnomalyMarker::height),
            BlockPos.CODEC.listOf(2, 2).optionalFieldOf("area").forGetter(AnomalyMarker::area),
            Vec3.CODEC.listOf().optionalFieldOf("route", List.of()).forGetter(AnomalyMarker::route),
            Placement.Exit.CODEC.optionalFieldOf("exit").forGetter(AnomalyMarker::exit),
            Codec.BOOL.optionalFieldOf("grounded", false).forGetter(AnomalyMarker::grounded)
    ).apply(i, AnomalyMarker::new));
    public static final AnomalyMarker NONE = new AnomalyMarker(List.of(), 1, new Vec3(0, 0.5, 0), 0, 0, Optional.empty(), List.of(), Optional.empty(), false);

    /** Which it is this time; empty for none. */
    Optional<ResourceLocation> draw(RandomSource random) {
        int all = anomaly.stream().mapToInt(One::weight).sum();
        if (all <= 0 || random.nextFloat() >= chance) return Optional.empty();
        int left = random.nextInt(all);
        for (One one : anomaly) if ((left -= one.weight()) < 0) return Optional.of(one.id());
        return Optional.empty();
    }
}
