package dev.apoc.raid.loot.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.sortie.RiskZones;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Blocks that become loot containers where the world put them (#86, way C), from
 * {@code data/<namespace>/apoc_raid/searchable_block/<name>.json}: chests, barrels, other mods' cabinets keep their own
 * look, shape and animation, and open a search of kind {@code type} instead of their own inventory.
 *
 * @param blocks     block ids, also of certain states only ({@code minecraft:furnace[lit=true]}), and {@code #tags}
 * @param type       the container kind ({@code apoc_raid/container_type}) they search as
 * @param dimensions the dimensions where (all of each); without it, the sortie's risk zone: the config's
 *                   {@code [sortie] riskDimensions} from {@code riskDistance} off the world spawn, whether the
 *                   extraction layer is on or not
 * @param parts      the other blocks of a container more than one block big: using one opens its main block's search
 */
public record SearchableBlock(List<String> blocks, ResourceLocation type, Optional<List<ResourceLocation>> dimensions, List<Part> parts) {
    public static final Codec<SearchableBlock> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("blocks").forGetter(SearchableBlock::blocks),
            ResourceLocation.CODEC.fieldOf("type").forGetter(SearchableBlock::type),
            ResourceLocation.CODEC.listOf().optionalFieldOf("dimensions").forGetter(SearchableBlock::dimensions),
            Part.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(SearchableBlock::parts)
    ).apply(i, SearchableBlock::new));

    /**
     * Another block of a container whose main block is one of {@link #blocks}: the top of a tall locker, the right half
     * of a long case.
     *
     * @param block a block id, of certain states only, or a {@code #tag}, as in {@link #blocks}
     * @param main  where the main block is from it; the main block faces the same way
     */
    public record Part(String block, Side main) {
        static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("block").forGetter(Part::block),
                Side.CODEC.fieldOf("main").forGetter(Part::main)
        ).apply(i, Part::new));
    }

    /**
     * Where a part's main block is, from the part: above or below it, or, by the part's own {@code facing}, in front of
     * it, behind it, to its left or right as seen from its front (facing north, left is east). A structure that was
     * mirrored swaps left and right, so the other side is looked at as well.
     */
    public enum Side implements StringRepresentable {
        UP, DOWN, LEFT, RIGHT, FRONT, BACK;

        static final Codec<Side> CODEC = StringRepresentable.fromEnum(Side::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Where the main block may be from a part at {@code pos} in {@code state}, the likelier first; none without a facing it needs. */
        List<BlockPos> mains(BlockPos pos, BlockState state) {
            Direction facing = facing(state);
            return switch (this) {
                case UP -> List.of(pos.above());
                case DOWN -> List.of(pos.below());
                case FRONT -> facing == null ? List.of() : List.of(pos.relative(facing));
                case BACK -> facing == null ? List.of() : List.of(pos.relative(facing.getOpposite()));
                case LEFT -> facing == null ? List.of() : List.of(pos.relative(facing.getClockWise()), pos.relative(facing.getCounterClockWise()));
                case RIGHT -> facing == null ? List.of() : List.of(pos.relative(facing.getCounterClockWise()), pos.relative(facing.getClockWise()));
            };
        }
    }

    /** A block's horizontal facing, from its {@code facing} property; null if it has none. */
    static @Nullable Direction facing(BlockState state) {
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (state.hasProperty(BlockStateProperties.FACING)) {
            Direction facing = state.getValue(BlockStateProperties.FACING);
            return facing.getAxis().isHorizontal() ? facing : null;
        }
        return null;
    }

    /** What the client needs to know which blocks may be searchable: the blocks and parts, not where. */
    public static final StreamCodec<ByteBuf, SearchableBlock> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SearchableBlock::blocks,
            ResourceLocation.STREAM_CODEC, SearchableBlock::type,
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Part::block, ByteBufCodecs.idMapper(i -> Side.values()[i], Side::ordinal), Part::main, Part::new)
                    .apply(ByteBufCodecs.list()), SearchableBlock::parts,
            (blocks, type, parts) -> new SearchableBlock(blocks, type, Optional.empty(), parts));

    /** Block ids, those of certain states, and tags, read once. */
    record Spec(Set<ResourceLocation> ids, List<InState> inState, List<TagKey<Block>> tags) {
        /** A block whose properties have these values. */
        record InState(ResourceLocation id, Map<String, String> values) {
            boolean matches(BlockState state) {
                if (!id.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()))) return false;
                return values.entrySet().stream().allMatch(e -> {
                    Property<?> property = state.getBlock().getStateDefinition().getProperty(e.getKey());
                    return property != null && is(state, property, e.getValue());
                });
            }

            private static <T extends Comparable<T>> boolean is(BlockState state, Property<T> property, String value) {
                return property.getName(state.getValue(property)).equals(value);
            }
        }

        static Spec of(List<String> names) {
            Set<ResourceLocation> ids = new HashSet<>();
            List<InState> inState = new ArrayList<>();
            List<TagKey<Block>> tags = new ArrayList<>();
            for (String name : names) {
                boolean tag = name.startsWith("#");
                int states = name.indexOf('[');
                ResourceLocation id = ResourceLocation.tryParse(tag ? name.substring(1) : states < 0 ? name : name.substring(0, states));
                if (id == null) continue;
                if (tag) {
                    tags.add(TagKey.create(Registries.BLOCK, id));
                } else if (states < 0) {
                    ids.add(id);
                } else {
                    Map<String, String> values = new HashMap<>();
                    for (String value : name.substring(states + 1).replace("]", "").split(",")) {
                        String[] pair = value.split("=", 2);
                        values.put(pair[0].trim(), pair.length == 2 ? pair[1].trim() : "");
                    }
                    inState.add(new InState(id, Map.copyOf(values)));
                }
            }
            return new Spec(Set.copyOf(ids), List.copyOf(inState), List.copyOf(tags));
        }

        boolean matches(BlockState state) {
            if (ids.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()))) return true;
            for (TagKey<Block> tag : tags) if (state.is(tag)) return true;
            for (InState one : inState) if (one.matches(state)) return true;
            return false;
        }
    }

    /** A {@link Part}, read once. */
    record PartMatcher(Spec spec, Side main) {}

    /** {@link #blocks} and {@link #parts}, read once. */
    record Matcher(SearchableBlock entry, Spec blocks, List<PartMatcher> parts) {
        static Matcher of(SearchableBlock entry) {
            return new Matcher(entry, Spec.of(entry.blocks()), entry.parts().stream().map(p -> new PartMatcher(Spec.of(List.of(p.block())), p.main())).toList());
        }

        /** Whether {@code state} is a main block of such a container. */
        boolean matches(BlockState state) {
            return blocks.matches(state);
        }

        /** The part {@code state} is of such a container; null if none. */
        @Nullable PartMatcher part(BlockState state) {
            for (PartMatcher part : parts) if (part.spec().matches(state)) return part;
            return null;
        }

        /** In the dimensions it names, else in the risk zone: the risk dimensions from {@code riskDistance} off spawn. */
        boolean appliesAt(ServerLevel level, BlockPos pos) {
            if (entry.dimensions().isPresent()) return entry.dimensions().get().contains(level.dimension().location());
            return RiskZones.contains(level.dimension().location(), pos, level.getSharedSpawnPos(), RaidConfig.riskDimensions(),
                    RaidConfig.riskMinDistance());
        }
    }
}
