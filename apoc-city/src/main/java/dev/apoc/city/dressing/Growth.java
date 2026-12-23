package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * One of the things a {@link Rule} puts down. A block of a mod that is not there is no error: the rule does without it.
 *
 * @param block  its id
 * @param weight how often it is this one of the rule's things
 * @param with   properties it is to have: {@code {"size": "small"}}
 * @param any    properties that may be anything: {@code ["variant", "facing"]}
 * @param cells  for one of several blocks one over the other, what each has besides, from the lowest: {@code
 *               [{"half": "lower"}, {"half": "upper"}]}
 * @param at     where each of those is, if they are not one over the other: as they are for the way it faces, nothing turns them
 */
public record Growth(ResourceLocation block, int weight, Map<String, String> with, List<String> any, List<Map<String, String>> cells, List<BlockPos> at) {
    private static final Codec<Map<String, String>> PROPERTIES = Codec.unboundedMap(Codec.STRING, Codec.STRING);
    public static final Codec<Growth> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("block").forGetter(Growth::block),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Growth::weight),
            PROPERTIES.optionalFieldOf("with", Map.of()).forGetter(Growth::with),
            Codec.STRING.listOf().optionalFieldOf("any", List.of()).forGetter(Growth::any),
            ExtraCodecs.nonEmptyList(PROPERTIES.listOf()).optionalFieldOf("cells", List.of(Map.of())).forGetter(Growth::cells),
            BlockPos.CODEC.listOf().optionalFieldOf("at", List.of()).forGetter(Growth::at)
    ).apply(i, Growth::new));

    Optional<Block> known() {
        return BuiltInRegistries.BLOCK.getOptional(block);
    }

    /**
     * Puts it down at {@code pos}, and over it if it is of several blocks.
     *
     * @param wall the side of a wall it is on; null if it is on none
     * @param dice for what may be anything
     * @return whether it could be there
     */
    boolean place(WorldGenLevel level, BlockPos pos, Direction wall, long dice) {
        Optional<Block> block = known();
        if (block.isEmpty()) return false;
        BlockState state = block.get().defaultBlockState();
        for (Map.Entry<String, String> p : with.entrySet()) state = set(state, p.getKey(), p.getValue());
        for (int i = 0; i < any.size(); i++) state = random(state, any.get(i), dice >>> 7 * i);
        BlockState there = level.getBlockState(pos);
        if (wall != null) {
            // In a corner it is on both walls.
            if (there.is(block.get())) state = there;
            state = set(state, wall.getName(), "true");
            if (!(property(state, wall.getName()) instanceof BooleanProperty)) state = set(state, "facing", wall.getOpposite().getName());
        }
        if (!there.is(block.get()) && !free(level, pos) || !state.canSurvive(level, pos)) return false;
        for (int i = at.isEmpty() ? 1 : 0; i < cells.size(); i++) if (!free(level, cell(pos, i))) return false;
        for (int up = 0; up < cells.size(); up++) {
            BlockState cell = state;
            for (Map.Entry<String, String> p : cells.get(up).entrySet()) cell = set(cell, p.getKey(), p.getValue());
            level.setBlock(cell(pos, up), cell, Block.UPDATE_CLIENTS);
        }
        return true;
    }

    private BlockPos cell(BlockPos pos, int i) {
        return i < at.size() ? pos.offset(at.get(i)) : pos.above(i);
    }

    static boolean free(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir();
    }

    private static Property<?> property(BlockState state, String name) {
        return state.getBlock().getStateDefinition().getProperty(name);
    }

    /** {@code state} with one property changed; as it is if it has no such property, or not that value of it. */
    private static BlockState set(BlockState state, String name, String value) {
        Property<?> property = property(state, name);
        return property == null ? state : set(state, property, value);
    }

    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
    }

    private static BlockState random(BlockState state, String name, long dice) {
        Property<?> property = property(state, name);
        if (property == null) return state;
        List<? extends Comparable<?>> values = List.copyOf(property.getPossibleValues());
        return set(state, name, name(property, values.get((int) Mth.positiveModulo(dice, values.size()))));
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String name(Property<T> property, Comparable<?> value) {
        return property.getName((T) value);
    }
}
