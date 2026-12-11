package dev.apoc.guns.round;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.guns.ApocGuns;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * What a round is.
 *
 * @param special the special round it is; empty for the ordinary one of its calibre
 * @param madeBy  who pressed it, by hand, at a bench; empty for nobody
 */
public record Round(Optional<ResourceLocation> special, Optional<String> madeBy) {
    static final MapCodec<Round> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("round").forGetter(Round::special),
            Codec.STRING.optionalFieldOf("made_by").forGetter(Round::madeBy)
    ).apply(i, Round::new));
    static final StreamCodec<ByteBuf, Round> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Round::special,
            ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Round::madeBy,
            Round::new);

    /** One like any other of its calibre. */
    public static final Round ORDINARY = new Round(Optional.empty(), Optional.empty());

    public static Round of(ResourceLocation special) {
        return new Round(Optional.ofNullable(special), Optional.empty());
    }

    /** What a stack of ammunition is of. */
    public static Round of(ItemStack ammo) {
        return new Round(Optional.ofNullable(ammo.get(ApocGuns.ROUND)), Optional.ofNullable(ammo.get(ApocGuns.MADE_BY)));
    }
}
