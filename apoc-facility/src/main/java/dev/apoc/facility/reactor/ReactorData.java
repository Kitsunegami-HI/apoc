package dev.apoc.facility.reactor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.radiation.Glow;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * What makes a radiation source one that can blow up ({@link Reactors}), as its data has it under {@code reactor}. Places are from
 * the middle of the source, in blocks, as they lie with it facing north, like those of its {@link Glow}, which it needs too: the pit
 * is there.
 *
 * @param stuck    the bundle one can push, block by block, its head first
 * @param horns    where her horns are; empty, and none sounds
 * @param seen     from where the blast is seen: whoever has a clear line to one of these is in the open
 * @param torn     the template of what is left: the blocks that are another once it has blown up
 * @param lid      the template of its lid where it comes down, later than the rest
 * @param corner   the north-west lower corner of both templates
 * @param lidFrom  the middle of the lid before
 * @param lidTo    and where it comes down
 * @param lidRound how far the lid goes from its middle
 */
public record ReactorData(List<Vec3> stuck, List<Vec3> horns, List<Vec3> seen, ResourceLocation torn, ResourceLocation lid, Vec3 corner, Vec3 lidFrom, Vec3 lidTo, float lidRound) {
    public static final Codec<ReactorData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Vec3.CODEC.listOf(1, 16).fieldOf("stuck").forGetter(ReactorData::stuck),
            Vec3.CODEC.listOf(0, 16).optionalFieldOf("horns", List.of()).forGetter(ReactorData::horns),
            Vec3.CODEC.listOf(1, 16).fieldOf("seen").forGetter(ReactorData::seen),
            ResourceLocation.CODEC.fieldOf("torn").forGetter(ReactorData::torn),
            ResourceLocation.CODEC.fieldOf("lid").forGetter(ReactorData::lid),
            Vec3.CODEC.fieldOf("corner").forGetter(ReactorData::corner),
            Vec3.CODEC.fieldOf("lid_from").forGetter(ReactorData::lidFrom),
            Vec3.CODEC.fieldOf("lid_to").forGetter(ReactorData::lidTo),
            Codec.floatRange(0.5f, 8).fieldOf("lid_round").forGetter(ReactorData::lidRound)
    ).apply(i, ReactorData::new));

    public CompoundTag save() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).getOrThrow();
    }

    /** The blocks of the bundle in the world, its head first. */
    public List<BlockPos> stuck(BlockPos source, Direction facing) {
        return stuck.stream().map(at -> BlockPos.containing(Glow.placed(at, Vec3.atCenterOf(source), facing))).toList();
    }

    /** {@code at}, one of its places, in the world. */
    static List<Vec3> placed(List<Vec3> at, BlockPos source, Direction facing) {
        return at.stream().map(p -> Glow.placed(p, Vec3.atCenterOf(source), facing)).toList();
    }
}
