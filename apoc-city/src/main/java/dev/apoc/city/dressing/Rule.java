package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;

/**
 * What of one kind grows or lies about in a town, and where: in patches, each thickest in its middle.
 *
 * @param where  the kind of place
 * @param things what is put there, one of them each time
 * @param chance how likely it is that there is a patch, in each stretch of {@code patch} blocks where one could be
 * @param patch  how long such a stretch is; a patch is from half of it to all of it across
 * @param fill   how much of the middle of a patch is covered; less toward its edge
 * @param length on a wall or under an edge, how many blocks up or down it goes: the most in the middle of a patch, the
 *               least at its edge
 * @param north  how many times as likely it is on the north side of a building, where the sun never comes
 * @param corner how many times as likely it is by a corner between two walls
 * @param bank   how many times as likely it is on a wall that holds a higher part of the town
 * @param on     on the ground, only on blocks of this tag
 * @param snow   whether it is so in the snow as well ({@link Snowfall})
 */
public record Rule(Where where, List<Growth> things, float chance, int patch, float fill, InclusiveRange<Integer> length, float north, float corner, float bank, Optional<TagKey<Block>> on, boolean snow) {
    /** The kinds of places in a town. All are out of doors. */
    public enum Where implements StringRepresentable {
        /** Up a wall, from its foot. */
        WALL_UP,
        /** Down a wall, from its top: over a parapet. */
        WALL_DOWN,
        /** Down from what juts out: a balcony, a broken floor, a highway's deck. */
        OVERHANG,
        /** On the ground along the foot of a wall. */
        WALL_FOOT,
        /** On the ground between two walls that meet. */
        CORNER,
        /** On the ground where one kind of it borders on another: a kerb, the edge of a road. */
        ROAD_EDGE,
        /** On the ground anywhere: the cracks. */
        OPEN,
        /** On the ground under a building that has come down in part. */
        RUIN;

        public static final Codec<Where> CODEC = StringRepresentable.fromEnum(Where::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        boolean onWall() {
            return this == WALL_UP || this == WALL_DOWN || this == OVERHANG;
        }
    }

    public static final Codec<Rule> CODEC = RecordCodecBuilder.create(i -> i.group(
            Where.CODEC.fieldOf("where").forGetter(Rule::where),
            ExtraCodecs.nonEmptyList(Growth.CODEC.listOf()).fieldOf("things").forGetter(Rule::things),
            Codec.floatRange(0, 1).fieldOf("chance").forGetter(Rule::chance),
            Codec.intRange(1, 32).optionalFieldOf("patch", 6).forGetter(Rule::patch),
            Codec.floatRange(0, 1).optionalFieldOf("fill", 0.8f).forGetter(Rule::fill),
            InclusiveRange.codec(Codec.INT, 1, 64).optionalFieldOf("length", new InclusiveRange<>(2, 8)).forGetter(Rule::length),
            Codec.floatRange(0, 16).optionalFieldOf("north", 1f).forGetter(Rule::north),
            Codec.floatRange(0, 16).optionalFieldOf("corner", 1f).forGetter(Rule::corner),
            Codec.floatRange(0, 16).optionalFieldOf("bank", 1f).forGetter(Rule::bank),
            TagKey.hashedCodec(Registries.BLOCK).optionalFieldOf("on").forGetter(Rule::on),
            Codec.BOOL.optionalFieldOf("snow", false).forGetter(Rule::snow)
    ).apply(i, Rule::new));

    /** How likely a patch is here. {@code wall} is the way from here to the wall; null where there is none. */
    float chance(Direction wall, boolean byCorner) {
        // A building's north side is north of it: one looks south at it.
        return chance * (wall == Direction.SOUTH ? north : 1) * (byCorner ? corner : 1);
    }

    /** How far it goes up or down where the patch is this thick. */
    int length(float thick, float roll) {
        return length.minInclusive() + Math.round((length.maxInclusive() - length.minInclusive()) * thick * (0.7f + 0.3f * roll));
    }

    /** One of the things that are there, by weight; none if none is. */
    Optional<Growth> pick(long dice) {
        List<Growth> there = things.stream().filter(t -> t.known().isPresent()).toList();
        int all = there.stream().mapToInt(Growth::weight).sum();
        if (all == 0) return Optional.empty();
        long at = Math.floorMod(dice, all);
        for (Growth t : there) if ((at -= t.weight()) < 0) return Optional.of(t);
        return Optional.empty();
    }
}
