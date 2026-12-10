package dev.apoc.raid.loot.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.sortie.RiskZones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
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
 */
public record SearchableBlock(List<String> blocks, ResourceLocation type, Optional<List<ResourceLocation>> dimensions) {
    public static final Codec<SearchableBlock> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("blocks").forGetter(SearchableBlock::blocks),
            ResourceLocation.CODEC.fieldOf("type").forGetter(SearchableBlock::type),
            ResourceLocation.CODEC.listOf().optionalFieldOf("dimensions").forGetter(SearchableBlock::dimensions)
    ).apply(i, SearchableBlock::new));

    /** {@link #blocks}, read once: the ids, those of certain states, and the tags. */
    record Matcher(SearchableBlock entry, Set<ResourceLocation> ids, List<InState> inState, List<TagKey<Block>> tags) {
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

        static Matcher of(SearchableBlock entry) {
            Set<ResourceLocation> ids = new HashSet<>();
            List<InState> inState = new ArrayList<>();
            List<TagKey<Block>> tags = new ArrayList<>();
            for (String name : entry.blocks()) {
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
            return new Matcher(entry, Set.copyOf(ids), List.copyOf(inState), List.copyOf(tags));
        }

        boolean matches(BlockState state) {
            if (ids.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()))) return true;
            for (TagKey<Block> tag : tags) if (state.is(tag)) return true;
            for (InState one : inState) if (one.matches(state)) return true;
            return false;
        }

        /** In the dimensions it names, else in the risk zone: the risk dimensions from {@code riskDistance} off spawn. */
        boolean appliesAt(ServerLevel level, BlockPos pos) {
            if (entry.dimensions().isPresent()) return entry.dimensions().get().contains(level.dimension().location());
            return RiskZones.contains(level.dimension().location(), pos, level.getSharedSpawnPos(), RaidConfig.riskDimensions(),
                    RaidConfig.riskMinDistance());
        }
    }
}
