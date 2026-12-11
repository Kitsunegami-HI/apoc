package dev.apoc.guns.bench;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.guns.round.RoundType;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Condition;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.fml.ModList;

/**
 * A kind of round that can be pressed at a reloading bench, and what a box of them is made of. In
 * {@code data/<namespace>/apoc_guns/reloading/<name>.json}.
 *
 * @param bench     the humblest bench that does it
 * @param round     the special round; empty for ordinary ones
 * @param ammo      the calibres it is pressed in; empty for all that the round is made in
 * @param except    those it is not, of them
 * @param boxed     how many make a box; empty for as many as {@link #BOXES} says of the calibre
 * @param condition who may; everyone if it is empty, or of a kind that belongs to a mod that is not there
 */
public record Pressing(Tier bench, Optional<ResourceLocation> round, List<ResourceLocation> ammo, List<ResourceLocation> except, Optional<Integer> boxed,
                       Part casing, Part primer, Part powder, Part bullet, Optional<Condition> condition) {
    /** So many of something. */
    public record Part(Ingredient of, int count) {
        static final Part NONE = new Part(Ingredient.EMPTY, 0);

        static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("of").forGetter(Part::of),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Part::count)
        ).apply(i, Part::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Part> STREAM_CODEC = StreamCodec.composite(
                Ingredient.CONTENTS_STREAM_CODEC, Part::of,
                ByteBufCodecs.VAR_INT, Part::count,
                Part::new);

        public boolean in(ItemStack stack) {
            return count == 0 || of.test(stack) && stack.getCount() >= count;
        }
    }

    private static final Codec<Optional<Condition>> CONDITION = Codec.PASSTHROUGH.flatXmap(Pressing::condition, condition -> DataResult.error(() -> "Not to be written"));

    public static final Codec<Pressing> CODEC = RecordCodecBuilder.create(i -> i.group(
            Tier.CODEC.optionalFieldOf("bench", Tier.WOODEN).forGetter(Pressing::bench),
            ResourceLocation.CODEC.optionalFieldOf("round").forGetter(Pressing::round),
            ResourceLocation.CODEC.listOf().optionalFieldOf("ammo", List.of()).forGetter(Pressing::ammo),
            ResourceLocation.CODEC.listOf().optionalFieldOf("except", List.of()).forGetter(Pressing::except),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("box").forGetter(Pressing::boxed),
            Part.CODEC.optionalFieldOf("casing", Part.NONE).forGetter(Pressing::casing),
            Part.CODEC.optionalFieldOf("primer", Part.NONE).forGetter(Pressing::primer),
            Part.CODEC.optionalFieldOf("powder", Part.NONE).forGetter(Pressing::powder),
            Part.CODEC.optionalFieldOf("bullet", Part.NONE).forGetter(Pressing::bullet),
            CONDITION.optionalFieldOf("condition", Optional.empty()).forGetter(Pressing::condition)
    ).apply(i, Pressing::new));

    public static final CodecJsonLoader<Pressing> LOADER = new CodecJsonLoader<>("apoc_guns/reloading", CODEC) {};
    /** How many make a box of a calibre, by its ammunition: {@code data/<namespace>/apoc_guns/box/<name>.json}. */
    public static final CodecJsonLoader<Map<ResourceLocation, Integer>> BOXES = new CodecJsonLoader<>("apoc_guns/box", Codec.unboundedMap(ResourceLocation.CODEC, ExtraCodecs.POSITIVE_INT)) {};
    /** Of one nobody says it of. */
    static final int BOX = 20;

    private static <T> DataResult<Optional<Condition>> condition(Dynamic<T> data) {
        ResourceLocation type = ResourceLocation.tryParse(data.get("type").asString(""));
        if (type != null && !ModList.get().isLoaded(type.getNamespace())) return DataResult.success(Optional.empty());
        return Condition.CODEC.parse(data).map(Optional::of);
    }

    /** In the order they are pressed. */
    public List<Part> parts() {
        return List.of(casing, primer, powder, bullet);
    }

    public boolean openTo(ServerPlayer player) {
        return condition.isEmpty() || condition.get().test(player);
    }

    public boolean madeIn(ResourceLocation ammunition) {
        return (ammo.isEmpty() || ammo.contains(ammunition)) && !except.contains(ammunition)
                && (round.isEmpty() || RoundTypes.get(round.get()).stream().anyMatch((RoundType type) -> type.madeIn(ammunition)));
    }

    /** How many of {@code ammunition} make a box. */
    public int box(ResourceLocation ammunition) {
        return boxed.isPresent() ? boxed.get() : BOXES.entries().values().stream().map(boxes -> boxes.get(ammunition)).filter(n -> n != null).findFirst().orElse(BOX);
    }
}
