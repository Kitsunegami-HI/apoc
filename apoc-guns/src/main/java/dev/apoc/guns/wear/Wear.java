package dev.apoc.guns.wear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * How worn a gun is, as shares of what a new one has.
 *
 * @param left how much it has left; at 0 it is worn out
 * @param most how much it can have again: repairs take something off that
 */
public record Wear(double left, double most) {
    /** Less than a shot takes: what is left over of many a small one taken off. */
    private static final double NOTHING = 1e-9;
    /** What one that says nothing of it is: new. */
    public static final Wear NEW = new Wear(1, 1);

    public static final Codec<Wear> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 1).fieldOf("left").forGetter(Wear::left),
            Codec.doubleRange(0, 1).optionalFieldOf("most", 1.0).forGetter(Wear::most)
    ).apply(i, Wear::new));
    public static final StreamCodec<ByteBuf, Wear> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Wear::left,
            ByteBufCodecs.DOUBLE, Wear::most,
            Wear::new);

    public Wear {
        most = Mth.clamp(most, 0, 1);
        left = left < NOTHING ? 0 : Math.min(left, most);
    }

    /** With {@code share} less left. */
    public Wear less(double share) {
        return new Wear(left - share, most);
    }

    /** Worn down to {@code to}. */
    public Wear to(double to) {
        return new Wear(Math.min(left, to), most);
    }

    /** How much there is to give back to it at {@code loss}, before what it can have again has come down to what it has. */
    public double toGive(double loss) {
        return (most - left) / (1 + loss);
    }

    /** Given back {@code amount}, or all there is to give, which takes {@code loss} times as much off what it can have again. */
    public Wear repaired(double amount, double loss) {
        double given = Mth.clamp(amount, 0, toGive(loss));
        return new Wear(left + given, most - given * loss);
    }

    /** How far past {@code below} it is: 0 with that much left or more, 1 with nothing. */
    public double past(double below) {
        return below <= 0 ? 0 : Mth.clamp(1 - left / below, 0, 1);
    }
}
