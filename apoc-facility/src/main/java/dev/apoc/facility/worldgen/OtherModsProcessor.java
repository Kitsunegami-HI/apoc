package dev.apoc.facility.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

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
 */
public final class OtherModsProcessor extends StructureProcessor {
    private static final DeferredRegister<StructureProcessorType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, ApocFacility.MODID);

    /** @param state as in a template: {@code Name}, and {@code Properties} if any */
    public record Swap(BlockPos at, CompoundTag state) {
        static final Codec<Swap> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("at").forGetter(Swap::at),
                CompoundTag.CODEC.fieldOf("state").forGetter(Swap::state)
        ).apply(i, Swap::new));

        /** The block's state; empty if its mod is not there. */
        Optional<BlockState> block() {
            ResourceLocation id = ResourceLocation.tryParse(state.getString("Name"));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) return Optional.empty();
            return Optional.of(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), state));
        }
    }

    public static final MapCodec<OtherModsProcessor> CODEC = Swap.CODEC.listOf().fieldOf("blocks").xmap(OtherModsProcessor::new, OtherModsProcessor::swaps);
    private static final Supplier<StructureProcessorType<OtherModsProcessor>> TYPE = TYPES.register("other_mods", () -> () -> CODEC);

    private final List<Swap> swaps;

    public OtherModsProcessor(List<Swap> swaps) {
        this.swaps = List.copyOf(swaps);
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    public List<Swap> swaps() {
        return swaps;
    }

    @Override
    public @Nullable StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureBlockInfo inTemplate, StructureBlockInfo placed,
                                                     StructurePlaceSettings settings) {
        for (Swap swap : swaps) {
            if (!swap.at().equals(inTemplate.pos())) continue;
            return swap.block().map(state -> new StructureBlockInfo(placed.pos(), state, null)).orElse(placed);
        }
        return placed;
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return TYPE.get();
    }
}
