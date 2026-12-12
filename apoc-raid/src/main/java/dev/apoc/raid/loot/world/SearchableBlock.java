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
import java.util.function.Predicate;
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
import net.minecraft.world.level.BlockGetter;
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
 * @param parts      the other blocks of containers more than one block big: using one opens its main block's search
 */
public record SearchableBlock(List<String> blocks, ResourceLocation type, Optional<List<ResourceLocation>> dimensions, List<Part> parts) {
    public static final Codec<SearchableBlock> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("blocks").forGetter(SearchableBlock::blocks),
            ResourceLocation.CODEC.fieldOf("type").forGetter(SearchableBlock::type),
            ResourceLocation.CODEC.listOf().optionalFieldOf("dimensions").forGetter(SearchableBlock::dimensions),
            Part.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(SearchableBlock::parts)
    ).apply(i, SearchableBlock::new));

    /**
     * Another block of a container more than one block big: the top of a tall locker, the right half of a long case. Its
     * kind and loot marks are its main block's.
     *
     * @param block a block id, of certain states only, or a {@code #tag}, as in {@link #blocks}
     * @param main  the main block it goes with, written the same way; only that, facing the same way, and only where
     *              data makes it a container
     * @param side  where the main block is from it
     */
    public record Part(String block, String main, Side side) {
        static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("block").forGetter(Part::block),
                Codec.STRING.fieldOf("main").forGetter(Part::main),
                Side.CODEC.fieldOf("side").forGetter(Part::side)
        ).apply(i, Part::new));
    }

    /**
     * Where a part's main block is, from the part: above or below it, or, by the part's own {@code facing}, in front of
     * it, behind it, to its left or right as seen from its front (facing north, left is east). A structure that was
     * mirrored swaps left and right, so for those the other side counts too ({@link PartMatcher#mainOf}).
     */
    public enum Side implements StringRepresentable {
        UP, DOWN, LEFT, RIGHT, FRONT, BACK;

        static final Codec<Side> CODEC = StringRepresentable.fromEnum(Side::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Which way the main block is from a part facing {@code facing}; null where that needs a facing and there is none. */
        @Nullable Direction from(@Nullable Direction facing) {
            if (this == UP) return Direction.UP;
            if (this == DOWN) return Direction.DOWN;
            if (facing == null) return null;
            return switch (this) {
                case FRONT -> facing;
                case BACK -> facing.getOpposite();
                case LEFT -> facing.getClockWise();
                default -> facing.getCounterClockWise();
            };
        }

        /** Whether mirroring a structure puts the main block on the other side. */
        boolean mirrors() {
            return this == LEFT || this == RIGHT;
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
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Part::block, ByteBufCodecs.STRING_UTF8, Part::main,
                    ByteBufCodecs.idMapper(i -> Side.values()[i], Side::ordinal), Part::side, Part::new).apply(ByteBufCodecs.list()), SearchableBlock::parts,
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

    /** The most blocks of a row looked along each way to tell whether a structure was mirrored. */
    private static final int ROW = 16;

    /** A {@link Part}, read once: its blocks, its main block's, and where that is. */
    record PartMatcher(Spec spec, Spec main, Side side) {
        /**
         * The main block of the part {@code state} at {@code pos}, or null if it goes with none: one its {@code main}
         * names, facing the same way, where its {@code side} says. For left and right a mirrored structure puts it on the
         * other side, which is told from the row of such parts and main blocks it stands in: of pairing them as written
         * and as mirrored, the way that leaves fewer parts alone; as written if both do as well. So a lone half next to
         * another container goes with nothing, and a row of pairs pairs as built, mirrored or not. Only blocks
         * {@code loaded} says are there are read.
         */
        @Nullable BlockPos mainOf(BlockGetter level, BlockPos pos, BlockState state, Predicate<BlockPos> loaded) {
            Direction facing = facing(state);
            Direction toward = side.from(facing);
            if (toward == null) return null;
            if (!side.mirrors()) {
                BlockPos main = pos.relative(toward);
                return loaded.test(main) && isMain(level.getBlockState(main), facing) ? main : null;
            }
            // The row through it along the side's axis, as long as parts and main blocks take turns: from the far end
            // away from where the main block should be, towards it.
            List<BlockPos> row = new ArrayList<>(List.of(pos));
            List<Boolean> parts = new ArrayList<>(List.of(true));
            boolean last = true;
            for (BlockPos at = pos.relative(toward.getOpposite()); row.size() <= ROW && loaded.test(at); at = at.relative(toward.getOpposite())) {
                Boolean part = kind(level.getBlockState(at), facing);
                if (part == null || part == last) break;
                row.addFirst(at);
                parts.addFirst(part);
                last = part;
            }
            int index = row.size() - 1;
            last = true;
            for (BlockPos at = pos.relative(toward); row.size() <= 2 * ROW && loaded.test(at); at = at.relative(toward)) {
                Boolean part = kind(level.getBlockState(at), facing);
                if (part == null || part == last) break;
                row.add(at);
                parts.add(part);
                last = part;
            }
            int[] written = pair(parts, true), mirrored = pair(parts, false);
            int[] chosen = lone(parts, mirrored) < lone(parts, written) ? mirrored : written;
            return chosen[index] < 0 ? null : row.get(chosen[index]);
        }

        private boolean isMain(BlockState state, @Nullable Direction facing) {
            return main.matches(state) && facing(state) == facing;
        }

        /** In a row: true for this part, false for its main block, null for anything else (or facing another way). */
        private @Nullable Boolean kind(BlockState state, @Nullable Direction facing) {
            if (facing(state) != facing) return null;
            if (spec.matches(state)) return true;
            return main.matches(state) ? false : null;
        }

        /**
         * Pairs a row of parts and main blocks taking turns, in the order towards where the main block is: each part with
         * the main block after it ({@code written}), or before it. For each, the index of its pair, or -1.
         */
        private static int[] pair(List<Boolean> parts, boolean written) {
            int[] pairs = new int[parts.size()];
            java.util.Arrays.fill(pairs, -1);
            for (int i = 0; i + 1 < parts.size(); i++) {
                if (parts.get(i) == written && pairs[i] < 0) {
                    pairs[i] = i + 1;
                    pairs[i + 1] = i;
                    i++;
                }
            }
            return pairs;
        }

        /** How many parts {@code pairs} leaves alone. */
        private static int lone(List<Boolean> parts, int[] pairs) {
            int lone = 0;
            for (int i = 0; i < pairs.length; i++) if (parts.get(i) && pairs[i] < 0) lone++;
            return lone;
        }
    }

    /** {@link #blocks} and {@link #parts}, read once. */
    record Matcher(SearchableBlock entry, Spec blocks, List<PartMatcher> parts) {
        static Matcher of(SearchableBlock entry) {
            return new Matcher(entry, Spec.of(entry.blocks()),
                    entry.parts().stream().map(p -> new PartMatcher(Spec.of(List.of(p.block())), Spec.of(List.of(p.main())), p.side())).toList());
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
