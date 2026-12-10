package dev.apoc.facility.worldgen;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What can be done to a building as it is generated, for the {@code worldgen/processor_list} data. */
public final class FacilityProcessors {
    private static final DeferredRegister<StructureProcessorType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, ApocFacility.MODID);

    static final Supplier<StructureProcessorType<OtherModsProcessor>> OTHER_MODS = register("other_mods", OtherModsProcessor.CODEC);
    static final Supplier<StructureProcessorType<PlainDoorsProcessor>> PLAIN_DOORS = register("plain_doors", PlainDoorsProcessor.CODEC);
    static final Supplier<StructureProcessorType<RuinProcessor>> RUIN = register("ruin", RuinProcessor.CODEC);

    private FacilityProcessors() {}

    private static <P extends StructureProcessor> Supplier<StructureProcessorType<P>> register(String name, MapCodec<P> codec) {
        return TYPES.register(name, () -> () -> codec);
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }
}
