package dev.apoc.guns.magazine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

/** Which magazine one is: for guns of a {@link Family}, and how big. */
public record Magazine(Family family, Size size) {
    public static final Codec<Magazine> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("ammo").forGetter(magazine -> magazine.family.ammo),
            Codec.STRING.fieldOf("kind").forGetter(magazine -> magazine.family.kind),
            Size.CODEC.optionalFieldOf("size", Size.STANDARD).forGetter(Magazine::size)
    ).apply(i, (ammo, kind, size) -> new Magazine(new Family(ammo, kind), size)));
    public static final StreamCodec<ByteBuf, Magazine> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, magazine -> magazine.family.ammo,
            ByteBufCodecs.STRING_UTF8, magazine -> magazine.family.kind,
            Size.STREAM_CODEC, Magazine::size,
            (ammo, kind, size) -> new Magazine(new Family(ammo, kind), size));

    /**
     * Guns that take each other's magazines: of one calibre, and one kind.
     *
     * @param ammo what they fire, as TaCZ names it
     * @param kind as TaCZ's gun packs sort guns: {@code pistol}, {@code rifle}…
     */
    public record Family(ResourceLocation ammo, String kind) {
        public MutableComponent kindName() {
            return Component.translatableWithFallback("magazine.apoc_guns.kind." + kind, kind);
        }
    }

    public enum Size implements StringRepresentable {
        STANDARD, EXTENDED, DRUM;

        public static final Codec<Size> CODEC = StringRepresentable.fromEnum(Size::values);
        public static final StreamCodec<ByteBuf, Size> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(Size::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Size::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
