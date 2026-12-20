package dev.apoc.gear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.GearQuery;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * What makes one of our items ({@link CarrierItem}, which never stack) a chest rig or a backpack: the component
 * {@code apoc_gear:carrier}, its kind and how many slots it has. Only our items count, so that nothing stacks with what
 * is inside it and shulker boxes and bundles, which ask the item, refuse a full one. What is in it is the vanilla
 * {@code minecraft:container} component on the same stack, so it goes wherever the stack goes.
 *
 * @param slots how many: a rig up to {@link #MAX_RIG}, a backpack up to {@link #MAX_BACKPACK}
 */
public record Carrier(Kind kind, int slots) {
    /** A rig's slots are drawn four to a row, three rows at most (lib's {@link GearQuery#MAX_RIG}, for other mods' menus). */
    public static final int MAX_RIG = GearQuery.MAX_RIG;
    /** A backpack's nine to a row, four rows at most ({@link GearQuery#MAX_BACKPACK}). */
    public static final int MAX_BACKPACK = GearQuery.MAX_BACKPACK;

    public enum Kind implements StringRepresentable {
        RIG("rig"),
        BACKPACK("backpack");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        public static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.idMapper(i -> values()[i], Kind::ordinal);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        /** The most slots one of this kind can have. */
        public int max() {
            return this == RIG ? MAX_RIG : MAX_BACKPACK;
        }
    }

    public Carrier {
        if (slots < 1 || slots > kind.max()) throw new IllegalArgumentException("a " + kind.name + " has 1 to " + kind.max() + " slots, not " + slots);
    }

    /** Read, a count out of range is brought into it. */
    public static final Codec<Carrier> CODEC = RecordCodecBuilder.create(i -> i.group(
            Kind.CODEC.fieldOf("kind").forGetter(Carrier::kind),
            Codec.INT.fieldOf("slots").forGetter(Carrier::slots)
    ).apply(i, Carrier::clamped));
    public static final StreamCodec<ByteBuf, Carrier> STREAM_CODEC = StreamCodec.composite(
            Kind.STREAM_CODEC, Carrier::kind, ByteBufCodecs.VAR_INT, Carrier::slots, Carrier::clamped);

    private static Carrier clamped(Kind kind, int slots) {
        return new Carrier(kind, Math.max(1, Math.min(kind.max(), slots)));
    }

    /** {@code stack}'s, if it is a carrier. */
    public static @Nullable Carrier of(ItemStack stack) {
        return stack.getItem() instanceof CarrierItem ? stack.get(ApocGear.CARRIER.get()) : null;
    }

    /** Whether {@code stack} is a carrier of {@code kind}. */
    public static boolean is(ItemStack stack, Kind kind) {
        Carrier carrier = of(stack);
        return carrier != null && carrier.kind() == kind;
    }

    /** Whether {@code stack} is a carrier with anything in it: such a one is worn, or lies on the ground, nowhere else. */
    public static boolean full(ItemStack stack) {
        return of(stack) != null && CarrierInventory.contents(stack).nonEmptyItems().iterator().hasNext();
    }
}
