package dev.apoc.skills;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.Skills;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * How a skill is learned, by players or by companions, and what it gives.
 *
 * @param practice how much practice each level takes, from the one before it; there are no levels past the last
 * @param tires    how much of the same in one round (a sortie) half its worth is gone after: of what comes on top of it, half
 *                 counts, on top of twice as much a third, and so on; 0 for never
 * @param times    what each number the skill changes is multiplied by at level {@link #FULL}; level by level it goes there in
 *                 equal steps, and as much further with each level past that
 */
public record Course(List<Double> practice, double tires, Map<ResourceLocation, Double> times) {
    /** The level the data tells the {@link #times} of: the highest anyone comes to who is born to nothing else. */
    public static final int FULL = 10;
    /** What one is born with who is born with nothing: from the bottom to {@link #FULL}. */
    public static final Skills.Grade PLAIN = new Skills.Grade(0, FULL);

    private static final Codec<Double> MORE = Codec.DOUBLE.validate(d -> d > 0 ? DataResult.success(d) : DataResult.error(() -> d + " is not more than nothing"));
    private static final Codec<Double> SOME = Codec.doubleRange(0, 1e9);

    public static final Codec<Course> CODEC = RecordCodecBuilder.create(i -> i.group(
            MORE.listOf(1, 100).fieldOf("practice").forGetter(Course::practice),
            SOME.optionalFieldOf("tires", 0.0).forGetter(Course::tires),
            Codec.unboundedMap(ResourceLocation.CODEC, SOME).fieldOf("times").forGetter(Course::times)
    ).apply(i, Course::new));

    public static final StreamCodec<FriendlyByteBuf, Course> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE.apply(ByteBufCodecs.list()), Course::practice,
            ByteBufCodecs.DOUBLE, Course::tires,
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.DOUBLE), Course::times,
            Course::new);

    public Course {
        practice = List.copyOf(practice);
        times = Map.copyOf(times);
    }

    /** All the practice it takes to come to {@code level} from the bottom. */
    public double needed(int level) {
        double all = 0;
        for (int i = 0; i < Math.min(level, practice.size()); i++) all += practice.get(i);
        return all;
    }

    /** The highest level one born with {@code born} comes to. */
    public int cap(Skills.Grade born) {
        return Math.min(born.cap(), practice.size());
    }

    /** The level of one born with {@code born} who has {@code done} so much since. */
    public int level(Skills.Grade born, double done) {
        double all = needed(born.start()) + done;
        int level = 0, cap = cap(born);
        // A hair short is there: a sum of many small ones.
        while (level < cap && all >= needed(level + 1) - 1e-6) level++;
        return level;
    }

    /** How much more practice it is to the level after {@link #level}; 0 at the highest. */
    public double left(Skills.Grade born, double done) {
        int level = level(born, done);
        return level >= cap(born) ? 0 : Math.max(0, needed(level + 1) - needed(born.start()) - done);
    }

    /** What {@code what} is multiplied by at {@code level}. */
    public double times(int level, ResourceLocation what) {
        Double full = times.get(what);
        return full == null || level == 0 ? 1 : Math.max(0, 1 + (full - 1) * level / FULL);
    }

    /** What {@code amount} counts for of one who has done {@code before} of the same this round. */
    public double counts(double before, double amount) {
        return tires <= 0 ? amount : tires * (Math.log1p((before + amount) / tires) - Math.log1p(before / tires));
    }
}
