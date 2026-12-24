package dev.apoc.land.look;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Something that grows or lies on the ground, drawn by weight from others. A block nobody has is no error: it does not come.
 *
 * @param block  its id
 * @param weight how often it is this one
 * @param with   properties it is to have
 * @param any    properties that may be anything
 * @param cells  for one of several blocks one over the other, what each has besides, from the lowest
 */
public record Growth(ResourceLocation block, int weight, Map<String, String> with, List<String> any, List<Map<String, String>> cells) {
    private static final Codec<Map<String, String>> PROPERTIES = Codec.unboundedMap(Codec.STRING, Codec.STRING);
    public static final Codec<Growth> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("block").forGetter(Growth::block),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Growth::weight),
            PROPERTIES.optionalFieldOf("with", Map.of()).forGetter(Growth::with),
            Codec.STRING.listOf().optionalFieldOf("any", List.of()).forGetter(Growth::any),
            ExtraCodecs.nonEmptyList(PROPERTIES.listOf()).optionalFieldOf("cells", List.of(Map.of())).forGetter(Growth::cells)
    ).apply(i, Growth::new));

    /** One of {@code things}, as {@code roll} (0 to 1) falls. */
    public static Growth pick(List<Growth> things, float roll) {
        int all = 0;
        for (Growth g : things) all += g.weight;
        float left = roll * all;
        for (Growth g : things) if ((left -= g.weight) < 0) return g;
        return things.getLast();
    }

    boolean is(TagKey<Block> tag) {
        return BuiltInRegistries.BLOCK.getHolder(block).filter(b -> b.is(tag)).isPresent();
    }

    void place(WorldGenLevel level, BlockPos pos, long dice) {
        place(level, pos, dice, Map.of());
    }

    /** @param more properties it is to have besides, those of them it knows */
    public void place(WorldGenLevel level, BlockPos pos, long dice, Map<String, String> more) {
        Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(this.block);
        if (block.isEmpty()) return;
        BlockState state = block.get().defaultBlockState();
        for (Map.Entry<String, String> p : with.entrySet()) state = set(state, p.getKey(), p.getValue());
        for (Map.Entry<String, String> p : more.entrySet()) state = set(state, p.getKey(), p.getValue());
        for (int i = 0; i < any.size(); i++) state = random(state, any.get(i), dice >>> 7 * i);
        for (int up = 0; up < cells.size(); up++) if (!level.getBlockState(pos.above(up)).isAir()) return;
        if (!state.canSurvive(level, pos)) return;
        for (int up = 0; up < cells.size(); up++) {
            BlockState cell = state;
            for (Map.Entry<String, String> p : cells.get(up).entrySet()) cell = set(cell, p.getKey(), p.getValue());
            level.setBlock(pos.above(up), cell, Block.UPDATE_CLIENTS);
        }
    }

    static BlockState set(BlockState state, String name, String value) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? state : set(state, property, value);
    }

    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
    }

    private static BlockState random(BlockState state, String name, long dice) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? state : random(state, property, dice);
    }

    private static <T extends Comparable<T>> BlockState random(BlockState state, Property<T> property, long dice) {
        List<T> values = List.copyOf(property.getPossibleValues());
        return state.setValue(property, values.get((int) Mth.positiveModulo(dice, values.size())));
    }
}
