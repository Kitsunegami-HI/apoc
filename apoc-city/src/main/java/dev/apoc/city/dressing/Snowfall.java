package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * How a town lies under the snow, where it stands in such a land: heaped against its walls and in its corners, deep on its roofs, ice under its eaves. It comes instead of what
 * grows and lies about elsewhere, but for the {@link Rule rules} that hold in the snow as well. The streets and houses are the same: what of theirs belongs to a summer goes.
 *
 * @param in     the land
 * @param drift  what lies: a block with {@code layers}
 * @param ice    what hangs, its {@code facing} the way out from under the eave
 * @param frozen how much of an eave has ice under it
 * @param gone   what is not there at all: weeds in the cracks, ivy
 * @param turned what is another block there: a roof of tiles one under snow, a green crown a white one
 * @param ridge  what lies along a roof's ridge instead of a slab, its {@code facing} across it
 * @param flat   what such slabs are where they make a flat roof
 * @param sticks what comes through where it lies thin, and {@code thin} how often
 */
public record Snowfall(TagKey<Biome> in, ResourceLocation drift, List<Growth> ice, float frozen, Set<ResourceLocation> gone, Map<ResourceLocation, ResourceLocation> turned, Map<ResourceLocation, Growth> ridge, ResourceLocation flat,
                       Growth sticks, float thin) {
    public static final Codec<Snowfall> CODEC = RecordCodecBuilder.create(i -> i.group(
            TagKey.hashedCodec(Registries.BIOME).fieldOf("in").forGetter(Snowfall::in),
            ResourceLocation.CODEC.fieldOf("drift").forGetter(Snowfall::drift),
            Growth.CODEC.listOf().fieldOf("ice").forGetter(Snowfall::ice),
            Codec.floatRange(0, 1).fieldOf("frozen").forGetter(Snowfall::frozen),
            ResourceLocation.CODEC.listOf().<Set<ResourceLocation>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("gone", Set.of()).forGetter(Snowfall::gone),
            Codec.unboundedMap(ResourceLocation.CODEC, ResourceLocation.CODEC).optionalFieldOf("turned", Map.of()).forGetter(Snowfall::turned),
            Codec.unboundedMap(ResourceLocation.CODEC, Growth.CODEC).optionalFieldOf("ridge", Map.of()).forGetter(Snowfall::ridge),
            ResourceLocation.CODEC.fieldOf("flat").forGetter(Snowfall::flat),
            Growth.CODEC.fieldOf("sticks").forGetter(Snowfall::sticks),
            Codec.floatRange(0, 1).fieldOf("thin").forGetter(Snowfall::thin)
    ).apply(i, Snowfall::new));

    boolean lies(WorldGenLevel level, BlockPos at) {
        return level.getBiome(at).is(in) && BuiltInRegistries.BLOCK.getOptional(drift).isPresent();
    }

    /** What is another block in the snow, all the way down a column. */
    boolean turn(WorldGenLevel level, BlockPos column, int ground) {
        boolean any = false;
        BlockPos.MutableBlockPos at = column.mutable();
        for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()); y >= ground - 2; y--) {
            BlockState state = level.getBlockState(at.setY(y));
            if (state.isAir()) continue;
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock()), other = turned.get(id);
            if (gone.contains(id)) {
                any |= level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            } else if (other != null) {
                BlockState its = BuiltInRegistries.BLOCK.getOptional(other).map(b -> b.withPropertiesOf(state)).orElse(state);
                any |= level.setBlock(at, its, Block.UPDATE_CLIENTS);
            } else if (ridge.containsKey(id) && state.hasProperty(SlabBlock.TYPE) && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) {
                boolean alongX = slab(level, at.east()) || slab(level, at.west()), alongZ = slab(level, at.north()) || slab(level, at.south());
                if (alongX && alongZ) {
                    any |= level.setBlock(at, BuiltInRegistries.BLOCK.getOptional(flat).map(Block::defaultBlockState).orElse(state), Block.UPDATE_CLIENTS);
                } else {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    any |= ridge.get(id).place(level, at.immutable(), alongX ? Direction.NORTH : Direction.EAST, 0);
                }
            }
        }
        return any;
    }

    /** Whether a slab of a roof is there, or what one of them has become already. */
    private boolean slab(WorldGenLevel level, BlockPos at) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock());
        return ridge.containsKey(id) || id.equals(flat) || ridge.values().stream().anyMatch(its -> its.block().equals(id));
    }

    /** So many layers at {@code at}, if anything lies there at all. */
    boolean lay(WorldGenLevel level, BlockPos at, float deep) {
        BlockState there = level.getBlockState(at), under = level.getBlockState(at.below());
        if (!there.isAir() && !there.is(Blocks.SNOW) || !under.isFaceSturdy(level, at.below(), Direction.UP)) return false;
        int layers = Mth.clamp(Math.round(deep), 1, 7);
        return level.setBlock(at, BuiltInRegistries.BLOCK.get(drift).defaultBlockState().setValue(BlockStateProperties.LAYERS, layers), Block.UPDATE_CLIENTS);
    }
}
