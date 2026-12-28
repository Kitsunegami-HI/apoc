package dev.apoc.facility.radiation;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What is to be seen and heard of a radiation source that flares ({@link Flare}), as its data has it under {@code glow}: a beam
 * of light standing up out of a pit of water, its boiling, and pipes that knock before it rises. All of it is optional, and
 * {@code {}} is a beam over the source alone. Places are from the middle of the source, in blocks, as they lie with it facing
 * north; {@link #placed} has them in the world.
 *
 * @param pit   the middle of the water's face
 * @param wide  how far the water goes from there
 * @param high  how high over the water the beam is still to be seen: it dies away over the upper half
 * @param pipes the way the knocking runs, from its first point to its last; empty, and none is heard
 * @param hull  two corners of the ship, or whatever has the pipes in it: what is in between hears the knocking wherever it is
 */
public record Glow(Vec3 pit, double wide, double high, List<Vec3> pipes, List<Vec3> hull) {
    /** A knock carries so far through the air; aboard it is nowhere fainter than so much; and so far outside the hull that is lost. */
    public static final double CARRIES = 64, ABOARD = 0.35, OUTSIDE = 24;

    public static final Codec<Glow> CODEC = RecordCodecBuilder.create(i -> i.group(
            Vec3.CODEC.optionalFieldOf("pit", Vec3.ZERO).forGetter(Glow::pit),
            Codec.doubleRange(0.5, 16).optionalFieldOf("wide", 3.0).forGetter(Glow::wide),
            Codec.doubleRange(1, 128).optionalFieldOf("high", 64.0).forGetter(Glow::high),
            Vec3.CODEC.listOf(0, 64).optionalFieldOf("pipes", List.of()).forGetter(Glow::pipes),
            Vec3.CODEC.listOf(0, 2).optionalFieldOf("hull", List.of()).forGetter(Glow::hull)
    ).apply(i, Glow::new));

    CompoundTag save() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).getOrThrow();
    }

    /** The same with its places in the world, of a source whose middle is {@code source}, and which faces {@code facing}. */
    Glow placed(Vec3 source, Direction facing) {
        return new Glow(placed(pit, source, facing), wide, high, pipes.stream().map(p -> placed(p, source, facing)).toList(),
                hull.stream().map(p -> placed(p, source, facing)).toList());
    }

    /** {@code at} in the world: a place from the middle of the source, as it lies with that facing north. */
    public static Vec3 placed(Vec3 at, Vec3 source, Direction facing) {
        return source.add(switch (facing) {
            case EAST -> new Vec3(-at.z, at.y, at.x);
            case SOUTH -> new Vec3(-at.x, at.y, -at.z);
            case WEST -> new Vec3(at.z, at.y, -at.x);
            default -> at;
        });
    }

    /** The point {@code share} (0 to 1) of the way along the pipes. */
    public Vec3 along(double share) {
        double all = 0;
        for (int i = 1; i < pipes.size(); i++) all += pipes.get(i).distanceTo(pipes.get(i - 1));
        double left = share * all;
        for (int i = 1; i < pipes.size(); i++) {
            double piece = pipes.get(i).distanceTo(pipes.get(i - 1));
            if (left <= piece && piece > 0) return pipes.get(i - 1).lerp(pipes.get(i), left / piece);
            left -= piece;
        }
        return pipes.getLast();
    }

    /** How loud, from 0 to 1, what sounds in the hull's steel at {@code at} is to an ear at {@code ear}. */
    public double heard(Vec3 ear, Vec3 at) {
        double air = 1 - ear.distanceTo(at) / CARRIES;
        double steel = hull.size() < 2 ? 0 : ABOARD * (1 - Math.sqrt(new AABB(hull.getFirst(), hull.getLast()).distanceToSqr(ear)) / OUTSIDE);
        return Math.max(0, Math.max(air, steel));
    }
}
