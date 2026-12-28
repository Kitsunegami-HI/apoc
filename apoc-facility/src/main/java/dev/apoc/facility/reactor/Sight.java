package dev.apoc.facility.reactor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.radiation.Glow;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * What a client has to know of a reactor that is going to blow up or has, to show it from however far off, without her chunks: where
 * things are, in the world.
 *
 * @param glow     its pit, its pipes and the hull they are heard in
 * @param horns    where the horns sound
 * @param lidFrom  the middle of its lid before the blast, and where that comes down
 * @param lidRound how far the lid goes from its middle
 */
public record Sight(Glow glow, List<Vec3> horns, Vec3 lidFrom, Vec3 lidTo, float lidRound) {
    public static final Codec<Sight> CODEC = RecordCodecBuilder.create(i -> i.group(
            Glow.CODEC.fieldOf("glow").forGetter(Sight::glow),
            Vec3.CODEC.listOf().optionalFieldOf("horns", List.of()).forGetter(Sight::horns),
            Vec3.CODEC.fieldOf("lid_from").forGetter(Sight::lidFrom),
            Vec3.CODEC.fieldOf("lid_to").forGetter(Sight::lidTo),
            Codec.FLOAT.fieldOf("lid_round").forGetter(Sight::lidRound)
    ).apply(i, Sight::new));

    static Sight of(ReactorData data, Glow placed, BlockPos source, Direction facing) {
        Vec3 at = Vec3.atCenterOf(source);
        return new Sight(placed, ReactorData.placed(data.horns(), source, facing), Glow.placed(data.lidFrom(), at, facing), Glow.placed(data.lidTo(), at, facing), data.lidRound());
    }

    /** The middle of the water's face in the pit: from there all distances count. */
    public Vec3 pit() {
        return glow.pit();
    }
}
