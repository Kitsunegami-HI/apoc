package dev.apoc.ark.moving;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.biome.Biome;

/**
 * A kind of structure that changes place ({@link MovingJobs}): {@code data/<namespace>/apoc_ark/moving_structure/<name>.json}.
 *
 * @param templates    the structure templates it is one of, drawn for each that comes; those that do not exist (their
 *                     mod missing) are left out, and with none left there is none of the kind
 * @param footing      how it sits on the ground
 * @param movesWith    what makes it go, and another come
 * @param count        how many come at a time
 * @param order        the kinds come lowest first (then by id), each keeping clear of those before it
 * @param distance     how near its middle may be to the anchor (where the camp is) and to any safehouse, in blocks, flat
 * @param gap          how near it may come to another structure that changes place, in blocks, flat
 * @param quiet        nobody may be this near, in blocks, flat, where one goes or comes: it waits for them to leave,
 *                     and comes elsewhere
 * @param step         how much the ground under it may rise and fall
 * @param easedStep    the same, once no such ground was found; trees are then cut down as well
 * @param depth        how many of its template's layers are in the ground: of one {@link Footing#FLAT}, those take its place
 *                     (1: its bottom layer is the ground); one {@link Footing#FLOATING} has none
 * @param height       {@link Footing#FLOATING}: how high its bottom is over the highest ground under it
 * @param highGround   it looks for a ridge or hilltop in biomes of this tag, its north side looking downhill
 * @param staysWithout whoever its markers put in stays behind as it goes, unless they bear this scoreboard tag then
 * @param processors   the structure processors its template goes through
 * @param asSaved      its blocks stay exactly as its template has them; else they join up with those beside them once it
 *                     stands (fences, panes), and what nothing holds falls
 * @param oneOf        of the kinds that name the same here only one comes at a time ({@link MovingKinds#tried}), whatever
 *                     their footings; they must move with the same
 */
public record MovingKind(List<ResourceLocation> templates, Footing footing, MovesWith movesWith, int count, int order, int distance, int gap,
                         int quiet, int step, int easedStep, int depth, IntProvider height, Optional<TagKey<Biome>> highGround,
                         Optional<String> staysWithout, Optional<ResourceLocation> processors, boolean asSaved,
                         Optional<ResourceLocation> oneOf) {
    /** The most blocks one is along any way: more are neither placed in a moment nor found room for. */
    public static final int MAX_SIZE = 48;

    /** How a structure sits on the ground. */
    public enum Footing implements StringRepresentable {
        /**
         * On ground levelled for it, sloped off round it: its bottom layer stands on the ground, which is trodden bare, or
         * {@code depth} deep in it, and what it leaves of the ground stays as it was.
         */
        FLAT("flat"),
        /** In the ground as that is, {@code depth} layers deep; the template says what is dug out. The ground round it stays as it is. */
        DUG("dug"),
        /** In the air, {@code height} over the ground, which stays as it is. */
        FLOATING("floating");

        public static final Codec<Footing> CODEC = StringRepresentable.fromEnum(Footing::values);
        private final String name;

        Footing(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** What makes a structure change place. */
    public enum MovesWith implements StringRepresentable {
        /** The ark mooring over another landing area. */
        ARK("ark"),
        /** That, and the map there made anew (the region's epoch). */
        MAP("map");

        public static final Codec<MovesWith> CODEC = StringRepresentable.fromEnum(MovesWith::values);
        private final String name;

        MovesWith(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final Codec<MovingKind> CODEC = RecordCodecBuilder.<MovingKind>create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("templates").forGetter(MovingKind::templates),
            Footing.CODEC.fieldOf("footing").forGetter(MovingKind::footing),
            MovesWith.CODEC.optionalFieldOf("moves_with", MovesWith.MAP).forGetter(MovingKind::movesWith),
            ExtraCodecs.intRange(0, 16).optionalFieldOf("count", 1).forGetter(MovingKind::count),
            Codec.INT.optionalFieldOf("order", 0).forGetter(MovingKind::order),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("distance", 128).forGetter(MovingKind::distance),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("gap", 96).forGetter(MovingKind::gap),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("quiet", 128).forGetter(MovingKind::quiet),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("step", 2).forGetter(MovingKind::step),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("eased_step", 4).forGetter(MovingKind::easedStep),
            ExtraCodecs.intRange(0, MAX_SIZE).optionalFieldOf("depth", 0).forGetter(MovingKind::depth),
            IntProvider.codec(0, 128).optionalFieldOf("height", ConstantInt.of(24)).forGetter(MovingKind::height),
            TagKey.hashedCodec(Registries.BIOME).optionalFieldOf("high_ground").forGetter(MovingKind::highGround),
            Codec.STRING.optionalFieldOf("stays_without").forGetter(MovingKind::staysWithout),
            ResourceLocation.CODEC.optionalFieldOf("processors").forGetter(MovingKind::processors),
            // Two as one: a group has sixteen at most.
            Codec.mapPair(Codec.BOOL.optionalFieldOf("as_saved", false), ResourceLocation.CODEC.optionalFieldOf("one_of"))
                    .forGetter(k -> Pair.of(k.asSaved(), k.oneOf()))
    ).apply(i, (templates, footing, movesWith, count, order, distance, gap, quiet, step, easedStep, depth, height, highGround, staysWithout, processors, last) ->
            new MovingKind(templates, footing, movesWith, count, order, distance, gap, quiet, step, easedStep, depth, height, highGround, staysWithout,
                    processors, last.getFirst(), last.getSecond()))).validate(k -> k.depth() > 0 && k.footing() == Footing.FLOATING
            ? DataResult.error(() -> "a structure that floats has no depth") : DataResult.success(k));

    public MovingKind {
        templates = List.copyOf(templates);
        easedStep = Math.max(step, easedStep);
    }
}
