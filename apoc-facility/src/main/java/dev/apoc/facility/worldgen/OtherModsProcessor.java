package dev.apoc.facility.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * Puts other mods' blocks in a building as it is generated, where the template has something of ours or vanilla's; what
 * the template has stays if the mod is not there. The template itself could not hold them: without the mod there would
 * be a hole.
 *
 * <pre>{@code
 * {"processor_type": "apoc_facility:other_mods", "blocks": [
 *   {"at": [7, 6, 11], "state": {"Name": "apoc_raid:pickup_beacon", "Properties": {"safehouse": "true"}}}
 * ]}
 * }</pre>
 *
 * {@code at} is the place in the template, as the template has it (not turned); the state is turned with the building.
 * {@code nbt} is the data of the block's entity, if it has one.
 */
public final class OtherModsProcessor extends StructureProcessor {
    /** @param state as in a template: {@code Name}, and {@code Properties} if any */
    public record Swap(BlockPos at, CompoundTag state, Optional<CompoundTag> nbt) {
        static final Codec<Swap> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("at").forGetter(Swap::at),
                CompoundTag.CODEC.fieldOf("state").forGetter(Swap::state),
                CompoundTag.CODEC.optionalFieldOf("nbt").forGetter(Swap::nbt)
        ).apply(i, Swap::new));

        public Swap(BlockPos at, CompoundTag state) {
            this(at, state, Optional.empty());
        }

        /** The block's state; empty if its mod is not there. */
        Optional<BlockState> block() {
            ResourceLocation id = ResourceLocation.tryParse(state.getString("Name"));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) return Optional.empty();
            return Optional.of(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), state));
        }
    }

    public static final MapCodec<OtherModsProcessor> CODEC = Swap.CODEC.listOf().fieldOf("blocks").xmap(OtherModsProcessor::new, OtherModsProcessor::swaps);

    private final List<Swap> swaps;

    public OtherModsProcessor(List<Swap> swaps) {
        this.swaps = List.copyOf(swaps);
    }

    public List<Swap> swaps() {
        return swaps;
    }

    @Override
    public @Nullable StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureBlockInfo inTemplate, StructureBlockInfo placed,
                                                     StructurePlaceSettings settings) {
        for (Swap swap : swaps) {
            if (!swap.at().equals(inTemplate.pos())) continue;
            return swap.block().map(state -> new StructureBlockInfo(placed.pos(), state, swap.nbt().map(CompoundTag::copy).orElse(null))).orElse(placed);
        }
        return placed;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return FacilityProcessors.OTHER_MODS.get();
    }
}
