package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What one anomaly is given beside its kind, by the marker that brought it ({@link dev.apoc.anomaly.marker.AnomalyMarkerBlockEntity});
 * all of it in the world as it is, already turned with the building.
 *
 * @param radius if more than 0, instead of its kind's
 * @param height the same
 * @param area   for a kind whose shape is an area: the blocks it takes up
 * @param route  where one that moves goes, from point to point and from the last back to the first
 * @param exit   where one that carries off whoever walks in takes them
 */
public record Placement(float radius, float height, Optional<AABB> area, List<Vec3> route, Optional<Exit> exit) {
    /**
     * @param at   where they stand after (their feet)
     * @param turn how far they are turned round, in degrees: who walks in at one end walks on out of the other
     */
    public record Exit(Vec3 at, float turn) {
        public static final Codec<Exit> CODEC = RecordCodecBuilder.create(i -> i.group(
                Vec3.CODEC.fieldOf("at").forGetter(Exit::at),
                Codec.FLOAT.optionalFieldOf("turn", 0f).forGetter(Exit::turn)
        ).apply(i, Exit::new));
    }

    public static final Placement NONE = new Placement(0, 0, Optional.empty(), List.of(), Optional.empty());

    private static final Codec<AABB> BOX = Vec3.CODEC.listOf(2, 2).xmap(l -> new AABB(l.get(0), l.get(1)), b -> List.of(b.getMinPosition(), b.getMaxPosition()));
    public static final Codec<Placement> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.optionalFieldOf("radius", 0f).forGetter(Placement::radius),
            Codec.FLOAT.optionalFieldOf("height", 0f).forGetter(Placement::height),
            BOX.optionalFieldOf("area").forGetter(Placement::area),
            Vec3.CODEC.listOf().optionalFieldOf("route", List.of()).forGetter(Placement::route),
            Exit.CODEC.optionalFieldOf("exit").forGetter(Placement::exit)
    ).apply(i, Placement::new));

    CompoundTag save() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).getOrThrow();
    }

    static Placement load(CompoundTag tag) {
        return CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(NONE);
    }
}
